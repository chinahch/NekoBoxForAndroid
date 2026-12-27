package io.nekohasekai.sagernet.ui.profile

import android.os.Bundle
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreference
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.EditTextPreferenceModifiers
import io.nekohasekai.sagernet.fmt.tsubasa.CONFIG_TYPE_TSUBASA
import io.nekohasekai.sagernet.fmt.tsubasa.TsubasaSpec
import io.nekohasekai.sagernet.fmt.tsubasa.toTsubasaSpec
import moe.matsuri.nb4a.proxy.config.ConfigBean

class TsubasaSettingsActivity : ProfileSettingsActivity<ConfigBean>() {

    override fun createEntity() = ConfigBean().apply {
        initializeDefaultValues()
        type = CONFIG_TYPE_TSUBASA
    }

    override fun ConfigBean.init() {
        val spec = toTsubasaSpec()
        DataStore.profileName = name
        DataStore.serverAddress = spec.serverAddress
        DataStore.serverPort = spec.serverPort
        DataStore.serverPassword = spec.password
        DataStore.profileCacheStore.putString("tsubasaLook", spec.look)
        DataStore.serverSNI = spec.sni
        DataStore.profileCacheStore.putString("tsubasaPaths", spec.paths.toString())
        DataStore.profileCacheStore.putString("tsubasaHop", spec.hop)
        DataStore.profileCacheStore.putString("tsubasaMaxRate", spec.maxRate)
        DataStore.profileCacheStore.putString("tsubasaWindow", spec.window)
        DataStore.profileCacheStore.putString("tsubasaFecTarget", spec.fecTarget)
        DataStore.profileCacheStore.putString("tsubasaIp", spec.ip)
        DataStore.profileCacheStore.putBoolean("tsubasaObfs", spec.obfs)
        DataStore.profileCacheStore.putBoolean("tsubasaStreamsTcp", spec.streamsTcp)
    }

    override fun ConfigBean.serialize() {
        val spec = TsubasaSpec(
            name = DataStore.profileName,
            serverAddress = DataStore.serverAddress,
            serverPort = DataStore.serverPort,
            password = DataStore.serverPassword,
            look = DataStore.profileCacheStore.getString("tsubasaLook").orEmpty(),
            sni = DataStore.serverSNI,
            paths = (DataStore.profileCacheStore.getString("tsubasaPaths")?.toIntOrNull() ?: 4).coerceIn(1, 16),
            hop = DataStore.profileCacheStore.getString("tsubasaHop").orEmpty(),
            maxRate = DataStore.profileCacheStore.getString("tsubasaMaxRate").orEmpty(),
            window = DataStore.profileCacheStore.getString("tsubasaWindow").orEmpty(),
            fecTarget = DataStore.profileCacheStore.getString("tsubasaFecTarget").orEmpty(),
            ip = DataStore.profileCacheStore.getString("tsubasaIp").orEmpty(),
            obfs = DataStore.profileCacheStore.getBoolean("tsubasaObfs", false),
            streamsTcp = DataStore.profileCacheStore.getBoolean("tsubasaStreamsTcp", true),
        )
        type = CONFIG_TYPE_TSUBASA
        name = spec.name
        serverAddress = spec.serverAddress
        serverPort = spec.serverPort
        config = spec.toJson()
    }

    override fun PreferenceFragmentCompat.createPreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        addPreferencesFromResource(R.xml.tsubasa_preferences)
        findPreference<EditTextPreference>(Key.SERVER_PORT)?.apply {
            setOnBindEditTextListener(EditTextPreferenceModifiers.Port)
        }
        findPreference<EditTextPreference>(Key.SERVER_PASSWORD)?.apply {
            summaryProvider = PasswordSummaryProvider
        }
        findPreference<SwitchPreference>("tsubasaStreamsTcp")?.isChecked =
            DataStore.profileCacheStore.getBoolean("tsubasaStreamsTcp", true)
    }
}
