import androidx.navigation3.runtime.*
import androidx.navigation3.ui.*
import kotlinx.serialization.Serializable
import androidx.window.core.layout.WindowSizeClass
import androidx.compose.material3.adaptive.*
import androidx.compose.material3.adaptive.layout.*
import androidx.compose.material3.adaptive.navigation3.*
import androidx.compose.material3.adaptive.navigationsuite.*
@Composable fun NotesPane(onOpen: (Long) -> Unit) { Button({ onOpen(1) }) { Text("open") } }
