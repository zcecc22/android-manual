import kotlin.time.Clock
data class NoteRow(val id: Long, val title: String, val done: Boolean, val updated: Long)
interface NoteDao { fun observeAll(): Flow<List<NoteRow>>; suspend fun insert(n: NoteRow); suspend fun setDone(id: Long, d: Boolean); suspend fun replaceAll(x: List<NoteRow>) }
class NotesApi(url: String) { suspend fun list(): List<NoteRow> = emptyList() }
interface Db { fun notes(): NoteDao }
fun openDatabase(c: Context): Db = TODO()
