import androidx.navigation3.runtime.*
import kotlinx.serialization.Serializable
import androidx.navigation3.ui.*
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
@Composable fun ListScreen(onOpen: (Long) -> Unit, onSettings: () -> Unit) { Column { Text("List"); Button({ onOpen(1) }) { Text("open1") }; Button({ onOpen(2) }) { Text("open2") } } }
fun observeNote(id: Long): Flow<Note?> = flowOf(Note(id, "note $id"))
class SideVm(val id: Long) : ViewModel() { val note = observeNote(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) }
@Composable fun DetailScreen(id: Long, onClose: () -> Unit) { val m = viewModel { SideVm(id) }; val n by m.note.collectAsStateWithLifecycle(); Column { Text(n?.title ?: ""); TextButton(onClose) { Text("Close") } } }
fun NavBackStack<NavKey>.goBack() { if (size > 1) removeAt(lastIndex) }
fun NavBackStack<NavKey>.navigate(key: NavKey) { if (lastOrNull() != key) add(key) }
