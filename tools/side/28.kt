import androidx.core.app.ServiceCompat
import androidx.core.app.NotificationCompat
fun recordingNotification(c: Context): Notification = NotificationCompat.Builder(c, "r").setSmallIcon(R.drawable.ic_note).build()
import android.Manifest
