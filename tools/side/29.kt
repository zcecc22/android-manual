import android.Manifest
import androidx.core.app.*
import com.example.notes.MainActivity
fun Context.has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
suspend fun Context.markDone(id: Long) {}
