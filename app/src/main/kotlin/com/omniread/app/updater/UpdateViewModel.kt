package com.omniread.app.updater

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omniread.app.BuildConfig
import com.omniread.updater.Abi
import com.omniread.updater.Edition
import com.omniread.updater.JdkHttpTransport
import com.omniread.updater.UpdateChecker
import com.omniread.updater.UpdateDownloader
import com.omniread.updater.UpdateStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UpdateUiState(
    val phase: Phase = Phase.Idle,
    val title: String = "",
    val detail: String = "",
    val progress: Float? = null,
    val newVersion: String? = null,
    val releaseNotes: String = "",
    val requiresPermission: Boolean = false,
) {
    enum class Phase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, VERIFYING, INSTALLING, ERROR }
}

class UpdateViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val transport = JdkHttpTransport()
    private val edition: Edition = if (BuildConfig.FLAVOR.equals("einkLite", ignoreCase = true)) Edition.EINK_LITE else Edition.FULL
    private val abi: Abi =
        when {
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" } -> Abi.ARM64_V8A
            Build.SUPPORTED_ABIS.any { it == "armeabi-v7a" } -> Abi.ARMEABI_V7A
            else -> Abi.UNIVERSAL
        }
    private val checker = UpdateChecker(transport, currentVersion = BuildConfig.VERSION_NAME, edition = edition, abi = abi)
    private val downloader = UpdateDownloader(transport)

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()
    private var pending: UpdateStatus.Available? = null
    private var etag: String? = null

    val currentVersion: String = BuildConfig.VERSION_NAME
    val flavorLabel: String = if (edition == Edition.EINK_LITE) "E-Ink Lite" else "Full"
    val abiLabel: String = Build.SUPPORTED_ABIS.joinToString(", ")

    fun checkForUpdates() {
        if (_state.value.phase == UpdateUiState.Phase.CHECKING || _state.value.phase == UpdateUiState.Phase.DOWNLOADING) return
        _state.value = UpdateUiState(UpdateUiState.Phase.CHECKING, "Проверяем обновления…", "GET /repos/thodstein/OmniRead/releases/latest")
        viewModelScope.launch {
            val (status, newEtag) = withContext(Dispatchers.IO) { checker.check(etag) }
            etag = newEtag
            when (status) {
                is UpdateStatus.UpToDate ->
                    _state.value =
                        UpdateUiState(
                            UpdateUiState.Phase.UP_TO_DATE,
                            "У вас последняя версия",
                            "Установлена $currentVersion ($flavorLabel, $abiLabel).",
                        )
                is UpdateStatus.Failed ->
                    _state.value =
                        UpdateUiState(UpdateUiState.Phase.ERROR, "Не удалось проверить обновления", status.message)
                is UpdateStatus.Available -> {
                    pending = status
                    val mb = "%.1f МБ".format(status.apk.sizeBytes / 1_048_576.0)
                    _state.value =
                        UpdateUiState(
                            UpdateUiState.Phase.AVAILABLE,
                            "Доступна версия ${status.newVersion}",
                            "${status.apk.name} · $mb · SHA-256 ${if (status.sums != null) "проверяется по SHA256SUMS.txt" else "не опубликован — установка будет отклонена"}",
                            newVersion = status.newVersion.toString(),
                            releaseNotes = status.release.notes,
                        )
                }
            }
        }
    }

    fun downloadAndInstall() {
        val update = pending ?: return
        if (_state.value.phase == UpdateUiState.Phase.DOWNLOADING) return
        val ctx = getApplication<Application>()
        _state.value =
            _state.value.copy(phase = UpdateUiState.Phase.DOWNLOADING, title = "Скачиваем ${update.apk.name}", detail = "0%", progress = 0f)
        viewModelScope.launch {
            try {
                val target = File(ctx.cacheDir, "updates/OmniRead-update.apk")
                val result =
                    withContext(Dispatchers.IO) {
                        downloader.download(update.apk, update.sums, target) { done, total ->
                            val frac = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                            _state.value =
                                _state.value.copy(
                                    progress = frac,
                                    detail = "${(frac * 100).toInt()}% · ${"%.1f".format(done / 1_048_576.0)} МБ",
                                )
                        }
                    }
                if (!result.verified) {
                    result.file.delete()
                    _state.value =
                        _state.value.copy(
                            phase = UpdateUiState.Phase.ERROR,
                            title = "Проверка SHA-256 не пройдена",
                            detail = "Файл удалён. Обновление не будет установлено.",
                            progress = null,
                        )
                    return@launch
                }
                _state.value =
                    _state.value.copy(
                        phase = UpdateUiState.Phase.VERIFYING,
                        title = "Проверяем подпись APK",
                        detail = "SHA-256 совпал: ${result.sha256.take(16)}…",
                        progress = 1f,
                    )
                val sameSigner = withContext(Dispatchers.IO) { ApkInstaller.isSameSigner(ctx, result.file) }
                if (!sameSigner) {
                    _state.value =
                        _state.value.copy(
                            phase = UpdateUiState.Phase.ERROR,
                            title = "Подпись APK не совпадает",
                            detail = "Сертификат нового APK отличается от установленного приложения — установка отклонена.",
                            progress = null,
                        )
                    return@launch
                }
                if (!ApkInstaller.canInstallPackages(ctx)) {
                    _state.value =
                        _state.value.copy(
                            phase = UpdateUiState.Phase.ERROR,
                            title = "Разрешите установку обновлений",
                            detail = "В настройках включите «Установка неизвестных приложений» для OmniRead и нажмите кнопку снова.",
                            requiresPermission = true,
                            progress = null,
                        )
                    return@launch
                }
                _state.value =
                    _state.value.copy(
                        phase = UpdateUiState.Phase.INSTALLING,
                        title = "Запускаем установщик",
                        detail = "PackageInstaller · ${result.file.name}",
                        progress = null,
                    )
                ApkInstaller.install(ctx, result.file) { ok, msg ->
                    if (!ok) {
                        _state.value =
                            _state.value.copy(phase = UpdateUiState.Phase.ERROR, title = "Установка не запущена", detail = msg)
                    }
                }
            } catch (e: Exception) {
                _state.value =
                    _state.value.copy(
                        phase = UpdateUiState.Phase.ERROR,
                        title = "Ошибка загрузки",
                        detail =
                            e.message ?: e.javaClass.simpleName,
                        progress = null,
                    )
            }
        }
    }

    fun openInstallPermissionSettings() = ApkInstaller.openInstallPermissionSettings(getApplication())
}
