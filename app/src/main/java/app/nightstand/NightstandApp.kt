package app.nightstand

import android.app.Application
import app.nightstand.core.Notifications
import app.nightstand.core.SettingsStore
import app.nightstand.data.WeatherRepository

class NightstandApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        WeatherRepository.init(this)
        Notifications.createChannels(this)
    }
}
