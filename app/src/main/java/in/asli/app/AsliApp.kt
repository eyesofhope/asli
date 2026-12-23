package `in`.asli.app

import android.app.Application
import `in`.asli.app.data.Repository

class AsliApp : Application() {
    val repository by lazy { Repository(this) }
}
