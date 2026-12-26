# 17 — Room

*After this chapter you can store structured data in SQLite with checked queries, watch it change, and upgrade the schema without losing what users have saved.*

---

## Setting up

Room turns annotated Kotlin into code for SQLite, and checks your SQL when you build. This chapter is about **Room 3**, in the package `androidx.room3`:

```toml
[versions]
room = "3.0.3"
sqlite = "2.7.1"
ksp = "2.3.16"

[libraries]
room-runtime = { module = "androidx.room3:room3-runtime", version.ref = "room" }
room-compiler = { module = "androidx.room3:room3-compiler", version.ref = "room" }
room-testing = { module = "androidx.room3:room3-testing", version.ref = "room" }
sqlite-bundled = { module = "androidx.sqlite:sqlite-bundled", version.ref = "sqlite" }

[plugins]
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
room = { id = "androidx.room3", version.ref = "room" }
```

```kotlin
// app/build.gradle.kts
plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.room.runtime)
    implementation(libs.sqlite.bundled)
    ksp(libs.room.compiler)
}
```

Commit the `schemas` folder. You'll need it for migrations.

> **In older code** you'll see `androidx.room`, Room 2. The annotations are nearly the same. Room 3 requires KSP, has only `suspend` functions and flows, and talks to SQLite through a *driver* instead of `SupportSQLiteDatabase`. `@TypeConverter` became `@ColumnTypeConverter`. Google has a [migration guide](https://developer.android.com/training/data-storage/room/migration-2-to-3).

---

## Entity, DAO, database

```kotlin
@Entity(tableName = "notes", indices = [Index("updated")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String = "",
    val done: Boolean = false,
    val updated: Long = 0,
)

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY updated DESC, id")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observe(id: Long): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE instr(lower(title), lower(:text)) > 0 ORDER BY title")
    suspend fun search(text: String): List<NoteEntity>

    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Upsert
    suspend fun upsert(note: NoteEntity)

    @Query("UPDATE notes SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean): Int

    @Delete
    suspend fun delete(note: NoteEntity)
}

@Database(entities = [NoteEntity::class], version = 1)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
}

fun openDatabase(context: Context): NotesDatabase =
    Room.databaseBuilder<NotesDatabase>(context.applicationContext, "notes.db")
        .setDriver(BundledSQLiteDriver())
        .build()
```

- **`suspend`** for a single answer, **`Flow`** for one that's kept up to date. All are safe to call on the main thread.
- **Parameters** are bound by name, `:id`. There's no way to inject SQL. But in a `LIKE`, a `%` or `_` that the user types still counts as a wildcard, which is why `search` uses `instr`. (`lower` only handles ASCII letters, as `LIKE` does.)
- A typo in a column's name is a *build* error.
- **`BundledSQLiteDriver`** ships a recent SQLite with your app, the same on every device. `AndroidSQLiteDriver` uses the system's, which is smaller and older.

Create **one** instance per process (chapter 20). Two instances don't notice each other's changes.

---

## Using it

```kotlin
val db = Room.inMemoryDatabaseBuilder<NotesDatabase>(context).setDriver(BundledSQLiteDriver()).build()
val dao = db.notes()

val id = dao.insert(NoteEntity(title = "Buy milk"))
dao.upsert(NoteEntity(id, "Buy oat milk"))
dao.observe(id).first()?.title                       // => "Buy oat milk"

dao.search("oat").size                               // => 1
dao.search("%").size                                 // => 0
dao.setDone(99, true)                                // => 0
dao.insert(NoteEntity(id, "again"))                  // Throws: SQLException: Error code: 1555
```

`Insert` returns the new ID, and an `UPDATE` or `DELETE` query the number of rows affected.

A flow runs its query again after each change to the *tables* it reads, even if its own result is the same. Add `distinctUntilChanged()` where that matters.

Room's entities are for storage. Convert them to your own types in the repository, so that a change to the schema doesn't spread through the UI:

```kotlin
data class NoteSummary(val id: Long, val title: String, val done: Boolean)

fun NoteEntity.toSummary() = NoteSummary(id, title, done)

fun NoteDao.summaries(): Flow<List<NoteSummary>> = observeAll().map { list -> list.map { it.toSummary() } }
```

---

## Queries for just what you need

A query can return any class whose properties match its columns:

```kotlin
data class DayCount(val day: String, val count: Int)

@Dao
interface StatsDao {
    @Query("""
        SELECT date(updated / 1000, 'unixepoch') AS day, COUNT(*) AS count
        FROM notes GROUP BY day ORDER BY day
    """)
    suspend fun perDay(): List<DayCount>

    @Query("SELECT * FROM notes WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<NoteEntity>
}
```

Lists for `IN` are expanded. SQLite limits the number of parameters, to 32,766 by default, so split up very long ones.

---

## Relations

A foreign key ties the tables together, and `@Relation` loads them together:

```kotlin
@Entity(
    tableName = "tags",
    foreignKeys = [ForeignKey(
        entity = NoteEntity::class,
        parentColumns = ["id"],
        childColumns = ["noteId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("noteId")],
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val name: String,
)

data class NoteWithTags(
    @Embedded val note: NoteEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["noteId"]) val tags: List<TagEntity>,
)

@Dao
interface TagDao {
    @Insert suspend fun insertNote(note: NoteEntity): Long
    @Insert suspend fun insertTags(tags: List<TagEntity>)

    @Transaction
    suspend fun insertWithTags(note: NoteEntity, tags: List<String>): Long {
        val id = insertNote(note)
        insertTags(tags.map { TagEntity(noteId = id, name = it) })
        return id
    }

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun withTags(id: Long): NoteWithTags?
}
```

`@Transaction` makes several statements succeed or fail as one. On a query with a `@Relation`, it ensures that both parts are read from the same state. Across several DAOs, use `db.withWriteTransaction { }`.

> ⚠️ **Gotcha:** `@Insert(onConflict = OnConflictStrategy.REPLACE)` *deletes* the old row and inserts a new one. With `CASCADE`, all the tags of the note are gone. `@Upsert` updates in place.

---

## Other types

Columns hold numbers, text, booleans, enums and byte arrays. For anything else, write a converter:

```kotlin
class Converters {
    @ColumnTypeConverter
    fun toInstant(millis: Long?): kotlin.time.Instant? =
        millis?.let { kotlin.time.Instant.fromEpochMilliseconds(it) }

    @ColumnTypeConverter
    fun fromInstant(instant: kotlin.time.Instant?): Long? = instant?.toEpochMilliseconds()
}
```

Register it with `@ColumnTypeConverters(Converters::class)` on the database class.

Enums are stored by name. Renaming a constant therefore breaks existing data.

---

## Migrations

When you change an entity, raise the version, and tell Room how to get from the old schema to the new one. Otherwise the app crashes when it opens an existing database.

**Simple additions** Room works out by itself, from the schema files:

```kotlin
@Database(
    entities = [NoteEntity::class, TagEntity::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class NotesDatabaseV2 : RoomDatabase()
```

New columns need `@ColumnInfo(defaultValue = "0")`. Renaming or deleting needs an `AutoMigrationSpec` that says which.

**Everything else** you write in SQL:

```kotlin
val MIGRATION_2_3 = object : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE notes ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("UPDATE notes SET pinned = 1 WHERE title LIKE '!%'")
    }
}
```

Pass it to the builder with `addMigrations(MIGRATION_2_3)`.

- A migration that has been released never changes again.
- Users skip versions. Someone will go from 1 to 7 in one step, and Room runs all the migrations in between.
- Test each one with `MigrationTestHelper` from `room3-testing`. It creates the old database from the schema file, runs the migration, and compares the result.

> ⚠️ **Gotcha:** `fallbackToDestructiveMigration(...)` deletes everything if a migration is missing. It's right for a cache and during development. In a released app that holds the user's data, it's a catastrophe that you'll only learn about from reviews.

---

## Performance

- Index the columns you filter and sort by. `EXPLAIN QUERY PLAN` in Android Studio's *Database Inspector* shows whether an index is used.
- Insert many rows in one call or one transaction. A thousand single inserts are a thousand transactions.
- For full-text search there's `@Fts5`. `instr` and `LIKE '%text%'` read the whole table, which is fine for a few thousand rows.
- Don't put images in the database. Store files, and keep the path.

---

## Rules of thumb

- One database instance per process.
- `Flow` to show data, `suspend` to change it.
- `@Upsert`, not `REPLACE`.
- Every schema change gets a version, a migration and a test.
- Commit the exported schemas.
- Entities stay in the data layer.
