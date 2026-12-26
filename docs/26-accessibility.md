# 26 — Accessibility

*After this chapter you can build screens that work with a screen reader, a keyboard and large text, and check that they do.*

---

## Why early

Something like one in six people has a disability, and everyone sometimes uses a phone with one hand, in the sun or without sound. If you use Material components and name things properly, most of it comes for free. Adding it later is what makes it expensive.

It also helps you: UI tests find elements through the same information (chapter 22).

---

## The semantics tree

Next to what's drawn, Compose maintains a second tree which says what things *mean*: this is a button, it's called "Save", it's disabled. Screen readers such as **TalkBack**, switch controls and tests use it.

`Button`, `Checkbox`, `Text` and the others fill it in. Your part is what they can't know.

---

## Name things

**Images and icons** need a description of their purpose, not of their looks. Or `null`, if they add nothing:

```kotlin
@Composable
fun Actions(onDelete: () -> Unit) {
    Row {
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.delete), contentDescription = "Delete note")
        }
        Icon(painterResource(R.drawable.list), contentDescription = null)      // decoration
        Text("Shopping")
    }
}
```

Not "trash can icon", and not "Delete button": TalkBack says "button" by itself.

**Clickable areas** need to say what happens:

```kotlin
@Composable
fun NoteItem(title: String, date: String, onOpen: () -> Unit) {
    Column(
        Modifier
            .clickable(onClickLabel = "Open note", onClick = onOpen)
            .padding(16.dp),
    ) {
        Text(title)
        Text(date)
    }
}
```

`clickable` merges its children, so TalkBack reads "Shopping, 3 March, double tap to open note" as one item. If you want to merge without a click, use `Modifier.semantics(mergeDescendants = true) { }`.

**Headings** let people jump from section to section:

```kotlin
@Composable
fun SectionTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}
```

---

## Rows with a control

A label next to a checkbox should be *one* target, and be announced as one:

```kotlin
@Composable
fun SettingRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)       // the row handles it
    }
}
```

`onCheckedChange = null` makes the switch purely visual. `selectable` with `Role.RadioButton` does the same for a choice of one.

---

## State and changes

Things you draw yourself need a role and a state:

```kotlin
@Composable
fun Rating(stars: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Rating"
            stateDescription = "$stars of 5 stars"
        },
    ) {
        for (i in 1..5) {
            Text(if (i <= stars) "★" else "☆", Modifier.clickable { onChange(i) }.padding(12.dp))
        }
    }
}
```

When something changes elsewhere on the screen, a sighted user notices. Announce it with a live region:

```kotlin
@Composable
fun Status(message: String) {
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
```

For errors in a text field, use the `isError` and `supportingText` parameters, which are read out.

---

## Actions behind gestures

Swiping, long presses and dragging can't be performed by everyone. Offer the same as named actions, which TalkBack shows in a menu:

```kotlin
@Composable
fun SwipeableNote(title: String, onDelete: () -> Unit, onArchive: () -> Unit) {
    Text(
        title,
        Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction("Delete") { onDelete(); true },
                CustomAccessibilityAction("Archive") { onArchive(); true },
            )
        },
    )
}
```

---

## Size and contrast

- **Touch targets of at least 48 dp.** Material components enlarge their touch area by themselves. For your own there's `Modifier.minimumInteractiveComponentSize()`.
- **Contrast of 4.5:1** for text, 3:1 for large text and icons. The theme's colour pairs satisfy it (chapter 21).
- **Never colour alone.** An error is red *and* has a text or an icon.
- **Text up to 200 %.** The system scales large text less than small text, but layouts still have to give way: minimum heights instead of fixed ones, `FlowRow` instead of `Row` for buttons, and everything scrollable.
- **Animations** can be switched off by the user. Compose takes the system's setting into account in its own animations. Autoplaying ones of yours should, too.

---

## Keyboard

Tablets and desktops have keyboards. Tab should reach every control, in a sensible order, and the focus must be visible. `clickable` and the Material components see to it. For your own, check that:

- `Modifier.pointerInput` alone isn't reachable by keyboard. Add `clickable`, or `focusable` with `onKeyEvent`.
- Order follows the order in the code. Correct it with `Modifier.semantics { traversalIndex = ... }` or `focusProperties` only if it's really wrong.
- Shortcuts such as Ctrl+S are expected on a desktop.

---

## Checking

1. **Turn on TalkBack** and use your app with your eyes closed, for five minutes. No tool replaces that. (Swipe to move, double tap to activate. Volume up and down together, held, turns it on and off if you've enabled the shortcut.)
2. **Accessibility Scanner**, an app by Google, marks small targets, weak contrast and missing labels.
3. **In tests:** `rule.enableAccessibilityChecks()`, from the artifact `ui-test-junit4-accessibility`, lets each action run the same checks. On a device.
4. **In previews:** `fontScale = 2f`.

```sh
adb shell settings put system font_scale 2.0
```

---

## Rules of thumb

- Every icon that can be tapped has a description of what it does. Decoration has `null`.
- One row, one target: `toggleable` or `selectable` on the row.
- Headings are marked.
- Every gesture has another way.
- 48 dp, 4.5:1, 200 %.
- Try it with TalkBack before every larger release.
