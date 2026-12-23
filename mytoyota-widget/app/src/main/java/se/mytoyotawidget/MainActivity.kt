package se.mytoyotawidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import se.mytoyotawidget.api.RemoteCommandType
import se.mytoyotawidget.api.ToyotaApiClient
import se.mytoyotawidget.api.ToyotaBrand
import se.mytoyotawidget.api.ToyotaConstants
import se.mytoyotawidget.api.VehicleSummary
import se.mytoyotawidget.data.WidgetPreferences
import se.mytoyotawidget.databinding.ActivityMainBinding
import se.mytoyotawidget.update.AppUpdateChecker
import se.mytoyotawidget.update.AppUpdateDownloader
import se.mytoyotawidget.update.AppUpdateInfo
import se.mytoyotawidget.update.AppUpdateNotifier
import se.mytoyotawidget.update.UpdateCheckWorker
import se.mytoyotawidget.widget.RemoteCommandWorker
import se.mytoyotawidget.widget.ToyotaControlWidgetProvider

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: WidgetPreferences
    private lateinit var api: ToyotaApiClient

    private var discoveredVehicles: List<VehicleSummary> = emptyList()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Handled gracefully whether granted or denied.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val baseLeft = binding.contentContainer.paddingLeft
        val baseTop = binding.contentContainer.paddingTop
        val baseRight = binding.contentContainer.paddingRight
        val baseBottom = binding.contentContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootScroll) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.contentContainer.setPadding(
                baseLeft,
                baseTop + bars.top,
                baseRight,
                baseBottom + maxOf(bars.bottom, ime.bottom),
            )
            insets
        }

        prefs = WidgetPreferences(this)
        api = ToyotaApiClient(prefs)

        AppUpdateNotifier.ensureChannel(this)
        UpdateCheckWorker.scheduleDaily(this)

        setupUi()
        restoreState()
        requestNotificationPermissionIfNeeded()

        if (prefs.isSignedIn()) {
            loadVehicles(silent = true)
        }
        if (intent?.getBooleanExtra(AppUpdateNotifier.EXTRA_FOCUS_UPDATES, false) == true) {
            checkForUpdatesNow(silent = false)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUpdateCard()
        refreshLogView()
    }

    private fun setupUi() {
        // Brand toggle
        if (prefs.getBrand() == ToyotaBrand.LEXUS) {
            binding.radioLexus.isChecked = true
        } else {
            binding.radioToyota.isChecked = true
        }

        // Sign in button
        binding.btnSignIn.setOnClickListener {
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()
            val brand = if (binding.radioLexus.isChecked) ToyotaBrand.LEXUS else ToyotaBrand.TOYOTA

            if (email.isBlank() || password.isBlank()) {
                Toast.makeText(this, "Enter your MyToyota email and password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            setBusy(true, "Signing in to MyToyota Europe…")
            lifecycleScope.launch {
                try {
                    prefs.saveCredentials(email, password, brand)
                    api.login(email, password, brand)
                    prefs.appendLog("Signed in as $email (${brand.label} EU)")
                    loadVehicles(silent = false)
                } catch (e: Exception) {
                    val msg = e.message ?: "Sign-in failed"
                    prefs.appendLog("Sign-in error: $msg")
                    setBusy(false, msg)
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.btnSignOut.setOnClickListener {
            prefs.signOut()
            discoveredVehicles = emptyList()
            binding.etPassword.setText("")
            binding.etCustomVehicleName.setText("")
            updateSignedInUi(false)
            ToyotaControlWidgetProvider.updateAllWidgets(this)
            prefs.appendLog("Signed out")
            refreshLogView()
        }

        // Vehicle spinner
        binding.spinnerVehicles.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selected = discoveredVehicles.getOrNull(position) ?: return
                prefs.saveSelectedVehicle(selected)
                binding.etCustomVehicleName.setText(prefs.getCustomVehicleName(selected.vin))
                updateVehicleDetails(selected)
                ToyotaControlWidgetProvider.updateAllWidgets(this@MainActivity)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.btnSaveVehicleName.setOnClickListener {
            saveCustomVehicleName()
        }
        binding.etCustomVehicleName.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveCustomVehicleName()
                true
            } else {
                false
            }
        }

        // Climate temperature slider
        binding.sliderTemp.addOnChangeListener { _, value, _ ->
            prefs.climateTempC = value.toDouble()
            binding.tvTempValue.text = "%.1f °C".format(value)
            ToyotaControlWidgetProvider.updateAllWidgets(this)
        }

        binding.switchFrontDefrost.setOnCheckedChangeListener { _, isChecked ->
            prefs.climateFrontDefrost = isChecked
        }
        binding.switchRearDefog.setOnCheckedChangeListener { _, isChecked ->
            prefs.climateRearDefog = isChecked
        }
        binding.switchSteeringHeater.setOnCheckedChangeListener { _, isChecked ->
            prefs.climateSteeringHeater = isChecked
        }

        // Safety switches
        binding.switchConfirmUnlock.setOnCheckedChangeListener { _, isChecked ->
            prefs.confirmUnlock = isChecked
        }
        binding.switchConfirmClimate.setOnCheckedChangeListener { _, isChecked ->
            prefs.confirmClimate = isChecked
        }

        // Pin 4x2 widget button
        binding.btnPinWidget.setOnClickListener {
            pinWidgetToHomeScreen()
        }

        // Direct test buttons
        binding.btnTestClimateStart.setOnClickListener {
            runVehicleAction("Starting climate…") { vin ->
                val res = api.startClimate(vin, prefs.getClimateStartOptions())
                if (res.success) {
                    prefs.markClimateStarted()
                    RemoteCommandWorker.scheduleClimatePoll(this@MainActivity, step = 0)
                }
                res.message
            }
        }
        binding.btnTestClimateStop.setOnClickListener {
            runVehicleAction("Stopping climate…") { vin ->
                val res = api.stopClimate(vin)
                if (res.success) {
                    prefs.markClimateStopped()
                    RemoteCommandWorker.cancelClimatePolls(this@MainActivity)
                }
                res.message
            }
        }
        binding.btnTestHazardsOn.setOnClickListener {
            runVehicleAction("Activating hazard lights…") { vin ->
                api.sendRemoteCommand(vin, RemoteCommandType.HAZARD_ON).message
            }
        }
        binding.btnTestHazardsOff.setOnClickListener {
            runVehicleAction("Stopping hazard lights…") { vin ->
                api.sendRemoteCommand(vin, RemoteCommandType.HAZARD_OFF).message
            }
        }
        binding.btnTestLock.setOnClickListener {
            runVehicleAction("Locking doors…") { vin ->
                val res = api.sendRemoteCommand(vin, RemoteCommandType.DOOR_LOCK)
                if (res.success) prefs.lockedState = true
                res.message
            }
        }
        binding.btnTestUnlock.setOnClickListener {
            runVehicleAction("Unlocking doors…") { vin ->
                val res = api.sendRemoteCommand(vin, RemoteCommandType.DOOR_UNLOCK)
                if (res.success) prefs.lockedState = false
                res.message
            }
        }
        binding.btnTestRefresh.setOnClickListener {
            runVehicleAction("Refreshing vehicle status…") { vin ->
                val live = api.fetchLiveStatus(vin, wakeVehicle = true)
                prefs.saveLiveStatus(live)
                if (!prefs.isClimateRunning()) {
                    RemoteCommandWorker.cancelClimatePolls(this@MainActivity)
                }
                val lockStr = when (live.locked) {
                    true -> "Locked"
                    false -> "Unlocked"
                    null -> "Lock: unknown"
                }
                val climateStr = live.climateStatus ?: "unknown"
                val tempStr = live.currentTempC?.let { " (%.1f°C)".format(it) } ?: ""
                "$lockStr • Climate: $climateStr$tempStr"
            }
        }

        // Updates & API watcher buttons
        binding.btnCheckUpdates.setOnClickListener {
            checkForUpdatesNow(silent = false)
        }
        binding.btnDownloadUpdate.setOnClickListener {
            val info = prefs.getAvailableAppUpdate()
            if (info != null) {
                downloadAndInstallUpdate(info)
            }
        }
        binding.btnApplyApiVersion.setOnClickListener {
            val upstream = prefs.upstreamClientVersion
            if (AppUpdateChecker.isValidSemver(upstream)) {
                prefs.clientVersionOverride = upstream
                val msg = "Now sending EU API header $upstream"
                prefs.appendLog(msg)
                refreshUpdateCard()
                refreshLogView()
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
        binding.btnResetApiVersion.setOnClickListener {
            prefs.clientVersionOverride = ""
            val msg = "API header reset to built-in ${ToyotaConstants.CLIENT_VERSION}"
            prefs.appendLog(msg)
            refreshUpdateCard()
            refreshLogView()
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnClearLog.setOnClickListener {
            prefs.clearLogs()
            refreshLogView()
        }
    }

    private fun saveCustomVehicleName() {
        val vin = prefs.selectedVin
        if (vin.isBlank()) {
            Toast.makeText(this, "Sign in and select a vehicle first", Toast.LENGTH_SHORT).show()
            return
        }
        val input = binding.etCustomVehicleName.text?.toString()?.trim().orEmpty()
        prefs.setCustomVehicleName(input, vin)
        binding.etCustomVehicleName.clearFocus()

        val active = discoveredVehicles.firstOrNull { it.vin == vin }
        if (active != null) {
            updateVehicleDetails(active)
        } else {
            binding.tvVehicleSummary.text = "${prefs.effectiveVehicleName} • VIN …${vin.takeLast(6)}"
        }

        ToyotaControlWidgetProvider.updateAllWidgets(this)
        val toastText = if (input.isBlank()) {
            "Reset to default name: ${prefs.effectiveVehicleName}"
        } else {
            "Widget name saved: ${prefs.effectiveVehicleName}"
        }
        prefs.appendLog(toastText)
        refreshLogView()
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
    }

    private fun restoreState() {
        binding.etEmail.setText(prefs.getEmail())
        binding.sliderTemp.value = prefs.climateTempC.toFloat().coerceIn(16.0f, 28.0f)
        binding.tvTempValue.text = "%.1f °C".format(binding.sliderTemp.value)
        binding.switchFrontDefrost.isChecked = prefs.climateFrontDefrost
        binding.switchRearDefog.isChecked = prefs.climateRearDefog
        binding.switchSteeringHeater.isChecked = prefs.climateSteeringHeater
        binding.switchConfirmUnlock.isChecked = prefs.confirmUnlock
        binding.switchConfirmClimate.isChecked = prefs.confirmClimate

        updateSignedInUi(prefs.isSignedIn())
        if (prefs.selectedVin.isNotBlank()) {
            binding.etCustomVehicleName.setText(prefs.getCustomVehicleName())
            binding.tvVehicleSummary.text =
                "${prefs.effectiveVehicleName} • VIN …${prefs.selectedVin.takeLast(6)}"
        }
        refreshLogView()
    }

    private fun loadVehicles(silent: Boolean) {
        if (!silent) {
            setBusy(true, "Loading vehicles…")
        }
        lifecycleScope.launch {
            try {
                val vehicles = api.getVehicles()
                discoveredVehicles = vehicles
                if (vehicles.isEmpty()) {
                    setBusy(false, "Signed in, but no connected vehicles found.")
                    updateSignedInUi(true)
                    return@launch
                }

                val labels = vehicles.map { v ->
                    val year = v.modelYear?.let { " ($it)" } ?: ""
                    val reg = v.registrationNumber?.let { " • $it" } ?: ""
                    "${v.displayName}$year$reg"
                }
                val adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    labels,
                )
                binding.spinnerVehicles.adapter = adapter

                val savedIndex = vehicles.indexOfFirst { it.vin == prefs.selectedVin }.coerceAtLeast(0)
                binding.spinnerVehicles.setSelection(savedIndex)
                val active = vehicles[savedIndex]
                prefs.saveSelectedVehicle(active)
                binding.etCustomVehicleName.setText(prefs.getCustomVehicleName(active.vin))
                updateVehicleDetails(active)

                updateSignedInUi(true)
                setBusy(false, "Connected to ${prefs.effectiveVehicleName}")
                prefs.appendLog("Loaded ${vehicles.size} vehicle(s); selected ${prefs.effectiveVehicleName}")
                ToyotaControlWidgetProvider.updateAllWidgets(this@MainActivity)
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to load vehicles"
                prefs.appendLog("Load vehicles error: $msg")
                setBusy(false, msg)
                if (!silent) {
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun updateVehicleDetails(vehicle: VehicleSummary) {
        val caps = vehicle.capabilities
        val supported = buildList {
            if (caps.climate) add("Climate")
            if (caps.doorLockUnlock) add("Lock/Unlock")
            if (caps.hazardLights) add("Hazards")
            if (caps.frontDefroster) add("Front Defrost")
            if (caps.rearDefogger) add("Rear Defog")
            if (caps.steeringHeater) add("Steering Heater")
        }
        val capText = if (supported.isEmpty()) "Capabilities not reported (commands still enabled)" else supported.joinToString(" • ")
        binding.tvVehicleSummary.text =
            "${prefs.effectiveVehicleName} • VIN …${vehicle.vin.takeLast(6)}\n$capText"
    }

    private fun runVehicleAction(progressText: String, block: suspend (String) -> String) {
        val vin = prefs.selectedVin
        if (!prefs.isSignedIn() || vin.isBlank()) {
            Toast.makeText(this, "Sign in and select a vehicle first", Toast.LENGTH_SHORT).show()
            return
        }
        setBusy(true, progressText)
        lifecycleScope.launch {
            try {
                val resultMsg = block(vin)
                prefs.lastStatusMessage = resultMsg
                prefs.appendLog(resultMsg)
                setBusy(false, resultMsg)
                ToyotaControlWidgetProvider.updateAllWidgets(this@MainActivity)
                Toast.makeText(this@MainActivity, resultMsg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                val err = e.message ?: "Command failed"
                prefs.appendLog("Error: $err")
                setBusy(false, err)
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun pinWidgetToHomeScreen() {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, ToyotaControlWidgetProvider::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetManager.isRequestPinAppWidgetSupported) {
            val accepted = appWidgetManager.requestPinAppWidget(provider, null, null)
            if (!accepted) {
                Toast.makeText(
                    this,
                    "Add manually: long-press Home Screen → Widgets → MyToyota 4×2",
                    Toast.LENGTH_LONG,
                ).show()
            }
        } else {
            Toast.makeText(
                this,
                "Long-press Home Screen → Widgets → MyToyota 4×2",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun updateSignedInUi(signedIn: Boolean) {
        binding.btnSignOut.visibility = if (signedIn) View.VISIBLE else View.GONE
        binding.cardVehicle.visibility = if (signedIn) View.VISIBLE else View.GONE
        binding.cardControls.visibility = if (signedIn) View.VISIBLE else View.GONE
        binding.tvAccountBadge.text = if (signedIn) {
            "Signed in: ${prefs.getEmail()} (Europe)"
        } else {
            "Not signed in • Region: Europe (Sweden)"
        }
    }

    private fun setBusy(busy: Boolean, statusText: String) {
        binding.progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        binding.tvStatusBanner.text = statusText
        binding.btnSignIn.isEnabled = !busy
        refreshLogView()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !prefs.askedNotificationPermission) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            prefs.askedNotificationPermission = true
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun refreshUpdateCard() {
        val installedVersion = BuildConfig.VERSION_NAME
        val activeApiVersion = prefs.getClientVersion()
        binding.tvVersionInfo.text = "Installed: v$installedVersion • API header: $activeApiVersion"

        var available = prefs.getAvailableAppUpdate()
        if (available != null && AppUpdateChecker.compareSemver(available.versionName, installedVersion) <= 0) {
            prefs.clearAvailableAppUpdate()
            available = null
        }

        val upstream = prefs.upstreamClientVersion
        val upstreamNewer = upstream.isNotBlank() &&
            AppUpdateChecker.compareSemver(upstream, activeApiVersion) > 0

        if (available != null) {
            val firstLine = available.releaseNotes.lines().firstOrNull { it.isNotBlank() }?.take(100)
            val banner = "New version available: v${available.versionName}"
            binding.tvUpdateStatus.text = if (firstLine != null) "$banner — $firstLine" else banner
            binding.btnDownloadUpdate.visibility = View.VISIBLE
            binding.btnDownloadUpdate.text = "Download & Update (v${available.versionName})"
        } else if (upstreamNewer) {
            binding.tvUpdateStatus.text =
                "Toyota/Lexus EU API updated to $upstream — apply header now or update the app."
            binding.btnDownloadUpdate.visibility = View.GONE
        } else {
            binding.tvUpdateStatus.text = "Up to date (checked daily via GitHub Releases & pytoyoda)"
            binding.btnDownloadUpdate.visibility = View.GONE
        }

        if (upstreamNewer) {
            binding.btnApplyApiVersion.visibility = View.VISIBLE
            binding.btnApplyApiVersion.text = "Apply API Header $upstream"
        } else {
            binding.btnApplyApiVersion.visibility = View.GONE
        }

        binding.btnResetApiVersion.visibility =
            if (prefs.clientVersionOverride.isNotBlank()) View.VISIBLE else View.GONE
    }

    private fun checkForUpdatesNow(silent: Boolean) {
        if (!silent) {
            setBusy(true, "Checking GitHub Releases & EU API…")
        }
        lifecycleScope.launch {
            val res = AppUpdateChecker.checkForUpdates(
                currentAppVersion = BuildConfig.VERSION_NAME,
                activeClientVersion = prefs.getClientVersion(),
            )
            prefs.lastUpdateCheckMs = System.currentTimeMillis()
            if (res.appUpdate != null) {
                prefs.saveAvailableAppUpdate(res.appUpdate)
            } else if (res.error == null) {
                prefs.clearAvailableAppUpdate()
            }
            if (res.upstreamClientVersion != null) {
                prefs.upstreamClientVersion = res.upstreamClientVersion
            }
            refreshUpdateCard()

            val statusMsg = when {
                res.appUpdate != null -> "New version available: v${res.appUpdate.versionName}"
                res.upstreamClientVersionNewer && res.upstreamClientVersion != null ->
                    "Toyota/Lexus EU API updated to ${res.upstreamClientVersion}"
                res.error != null -> res.error
                else -> "Up to date"
            }
            prefs.appendLog("Update check: $statusMsg")
            setBusy(false, statusMsg)
            if (!silent) {
                Toast.makeText(this@MainActivity, statusMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            Toast.makeText(
                this,
                "Allow \"Install unknown apps\" for MyToyota Widget, then tap Update again.",
                Toast.LENGTH_LONG,
            ).show()
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName"),
            )
            startActivity(settingsIntent)
            return
        }

        setBusy(true, "Downloading v${info.versionName}…")
        binding.btnDownloadUpdate.isEnabled = false
        lifecycleScope.launch {
            try {
                val apkFile = AppUpdateDownloader.downloadApk(
                    this@MainActivity,
                    info.downloadUrl,
                    info.assetName,
                )
                prefs.appendLog("Downloaded ${info.assetName}, launching installer")
                setBusy(false, "New version available: v${info.versionName}")
                startActivity(AppUpdateDownloader.buildInstallIntent(this@MainActivity, apkFile))
            } catch (e: Exception) {
                val err = e.message ?: "Update download failed"
                prefs.appendLog("Update download error: $err")
                setBusy(false, err)
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
            } finally {
                binding.btnDownloadUpdate.isEnabled = true
            }
        }
    }

    private fun refreshLogView() {
        val logs = prefs.getLogs()
        binding.tvActivityLog.text = if (logs.isEmpty()) {
            "No activity yet."
        } else {
            logs.joinToString("\n")
        }
    }
}
