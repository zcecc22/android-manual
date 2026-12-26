import androidx.work.*
import androidx.work.Constraints
interface Uploader { suspend fun upload(id: Long) }
var fail = false
val Context.uploader: Uploader get() = object : Uploader { override suspend fun upload(id: Long) { if (fail) throw IOException("x") } }
//!top whenConvenient
//!skip TestListenableWorkerBuilder
