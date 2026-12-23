package se.toyotalexuswidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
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
import se.toyotalexuswidget.api.RemoteCommandType
import se.toyotalexuswidget.api.SeatMode
import se.toyotalexuswidget.api.VehicleApiClient
import se.toyotalexuswidget.api.VehicleBrand
import se.toyotalexuswidget.api.VehicleConstants
import se.toyotalexuswidget.api.VehicleSummary
import se.toyotalexuswidget.data.AppThemeMode
import se.toyotalexuswidget.data.BrandStyleOverride
import se.toyotalexuswidget.data.WidgetPreferences
import se.toyotalexuswidget.databinding.ActivityMainBinding
import se.toyotalexuswidget.update.AppUpdateChecker
import se.toyotalexuswidget.update.AppUpdateDownloader
import se.toyotalexuswidget.update.AppUpdateInfo
import se.toyotalexuswidget.update.AppUpdateNotifier
import se.toyotalexuswidget.update.UpdateCheckWorker
import se.toyotalexuswidget.widget.Climate1x1WidgetProvider
import se.toyotalexuswidget.widget.ClimateHazard2x1WidgetProvider
import se.toyotalexuswidget.widget.Control4x2WidgetProvider
import se.toyotalexuswidget.widget.RemoteCommandWorker
import se.toyotalexuswidget.widget.UnifiedWidgetUpdater

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: WidgetPreferences
    private lateinit var api: VehicleApiClient
    private lateinit var appliedBrand: VehicleBrand

    private var discoveredVehicles: List<VehicleSummary> = emptyList()
    private var activeTabId: Int = R.id.nav_vehicle
    private var isUpdatingThemeUi: Boolean = false
    private var isPopulatingVehicleSpinner: Boolean = false

    private val seatModes = listOf(
        SeatMode.OFF,
        SeatMode.HEATER,
        SeatMode.VENTILATION,
    )

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Handled gracefully whether granted or denied.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = WidgetPreferences(this)
        appliedBrand = prefs.effectiveVisualBrand
        setTheme(
            if (appliedBrand == VehicleBrand.LEXUS) {
                R.style.Theme_Unified_Lexus
            } else {
                R.style.Theme_Unified_Toyota
            },
        )
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val isLightTheme = !isNightModeActive()
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = isLightTheme
        insetsController.isAppearanceLightNavigationBars = isLightTheme

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyBrandHeaderText()
        applySystemBarInsets()

        api = VehicleApiClient(prefs)

        AppUpdateNotifier.ensureChannel(this)
        UpdateCheckWorker.scheduleDaily(this)

        setupUi()
        restoreState()
        requestNotificationPermissionIfNeeded()

        val focusUpdates = intent?.getBooleanExtra(AppUpdateNotifier.EXTRA_FOCUS_UPDATES, false) == true
        val restoredTab = savedInstanceState?.getInt(STATE_ACTIVE_TAB, 0) ?: 0
        val initialTab = when {
            focusUpdates -> R.id.nav_account
            restoredTab != 0 -> restoredTab
            !prefs.isSignedIn() -> R.id.nav_account
            else -> R.id.nav_vehicle
        }
        binding.bottomNav.selectedItemId = initialTab
        showTab(initialTab, animate = false)

        if (prefs.isSignedIn()) {
            loadVehicles(silent = true)
        }
        if (focusUpdates) {
            checkForUpdatesNow(silent = false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_ACTIVE_TAB, activeTabId)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.effectiveVisualBrand != appliedBrand) {
            recreate()
            return
        }
        refreshUpdateCard()
        refreshLogView()
        UnifiedWidgetUpdater.updateAllWidgets(this)
    }

    private fun applyBrandHeaderText() {
        if (appliedBrand == VehicleBrand.LEXUS) {
            binding.tvBrandWordmark.setText(R.string.brand_wordmark_lexus)
            binding.tvBrandSubtitle.setText(R.string.brand_subtitle_lexus)
        } else {
            binding.tvBrandWordmark.setText(R.string.brand_wordmark_toyota)
            binding.tvBrandSubtitle.setText(R.string.brand_subtitle_toyota)
        }
    }

    private fun maybeRecreateForBrandChange(targetTabId: Int? = null): Boolean {
        if (prefs.effectiveVisualBrand == appliedBrand) return false
        if (targetTabId != null) {
            activeTabId = targetTabId
        }
        UnifiedWidgetUpdater.updateAllWidgets(this)
        recreate()
        return true
    }

    private fun isNightModeActive(): Boolean {
        val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMask == Configuration.UI_MODE_NIGHT_YES
    }

    private fun applyThemeSelection(mode: AppThemeMode) {
        if (mode == prefs.themeMode) return
        prefs.themeMode = mode
        UnifiedWidgetUpdater.updateAllWidgets(this)
        mode.applyNightMode()
    }

    private fun applyBrandStyleOverride(override: BrandStyleOverride) {
        if (override == prefs.brandStyleOverride) return
        prefs.brandStyleOverride = override
        UnifiedWidgetUpdater.updateAllWidgets(this)
        maybeRecreateForBrandChange(targetTabId = activeTabId)
    }

    private fun applySystemBarInsets() {
        val headerBaseTop = binding.headerBar.paddingTop
        val headerBaseLeft = binding.headerBar.paddingLeft
        val headerBaseRight = binding.headerBar.paddingRight
        val headerBaseBottom = binding.headerBar.paddingBottom

        val navBaseBottom = binding.bottomNav.paddingBottom
        val navBaseLeft = binding.bottomNav.paddingLeft
        val navBaseRight = binding.bottomNav.paddingRight
        val navBaseTop = binding.bottomNav.paddingTop

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.headerBar.setPadding(
                headerBaseLeft,
                headerBaseTop + bars.top,
                headerBaseRight,
                headerBaseBottom,
            )
            val bottomInset = maxOf(bars.bottom, ime.bottom)
            binding.bottomNav.setPadding(
                navBaseLeft,
                navBaseTop,
                navBaseRight,
                navBaseBottom + bottomInset,
            )
            insets
        }
    }

    private fun setupUi() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            showTab(item.itemId, animate = true)
            true
        }

        binding.btnGoToAccount.setOnClickListener {
            binding.bottomNav.selectedItemId = R.id.nav_account
        }

        binding.pillHeaderVehicle.setOnClickListener {
            binding.bottomNav.selectedItemId = if (prefs.isSignedIn()) R.id.nav_vehicle else R.id.nav_account
        }

        binding.btnToggleTheme.setOnClickListener {
            val target = if (isNightModeActive()) AppThemeMode.LIGHT else AppThemeMode.DARK
            applyThemeSelection(target)
        }

        binding.toggleThemeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingThemeUi) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnThemeDark -> AppThemeMode.DARK
                R.id.btnThemeLight -> AppThemeMode.LIGHT
                else -> AppThemeMode.SYSTEM
            }
            applyThemeSelection(mode)
        }

        binding.toggleBrandStyleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingThemeUi) return@addOnButtonCheckedListener
            val override = when (checkedId) {
                R.id.btnBrandLexus -> BrandStyleOverride.LEXUS
                R.id.btnBrandToyota -> BrandStyleOverride.TOYOTA
                else -> BrandStyleOverride.AUTO
            }
            applyBrandStyleOverride(override)
        }

        binding.switchWidgetMatchTheme.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingThemeUi) return@setOnCheckedChangeListener
            prefs.widgetMatchesTheme = isChecked
            UnifiedWidgetUpdater.updateAllWidgets(this)
        }

        binding.btnSignIn.setOnClickListener {
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()

            if (email.isBlank() || password.isBlank()) {
                Toast.makeText(this, R.string.toast_enter_credentials, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            setBusy(true, getString(R.string.status_signing_in))
            lifecycleScope.launch {
                try {
                    prefs.saveCredentials(email, password)
                    api.login(email, password)
                    prefs.appendLog("Signed in as $email (Toyota/Lexus EU)")
                    loadVehicles(silent = false, switchToVehicleTab = true)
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
            UnifiedWidgetUpdater.updateAllWidgets(this)
            prefs.appendLog("Signed out")
            refreshLogView()
        }

        binding.spinnerVehicles.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isPopulatingVehicleSpinner) return
                val selected = discoveredVehicles.getOrNull(position) ?: return
                val changedVin = selected.vin != prefs.selectedVin
                val changedBrand = selected.brand != prefs.selectedVehicleBrand
                prefs.saveSelectedVehicle(selected)
                binding.etCustomVehicleName.setText(prefs.getCustomVehicleName(selected.vin))
                updateVehicleDetails(selected)
                UnifiedWidgetUpdater.updateAllWidgets(this@MainActivity)
                if (changedVin || changedBrand) {
                    maybeRecreateForBrandChange(targetTabId = activeTabId)
                }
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

        // Climate controls
        binding.sliderTemp.addOnChangeListener { _, value, _ ->
            prefs.climateTempC = value.toDouble()
            binding.tvTempValue.text = "%.1f °C".format(value)
            UnifiedWidgetUpdater.updateAllWidgets(this)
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

        val seatLabels = listOf(
            getString(R.string.seat_off),
            getString(R.string.seat_heater),
            getString(R.string.seat_ventilation),
        )
        val seatAdapter = ArrayAdapter(this, R.layout.item_spinner_selected, seatLabels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerDriverSeat.adapter = seatAdapter
        binding.spinnerPassengerSeat.adapter = seatAdapter

        binding.spinnerDriverSeat.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.driverSeatMode = seatModes.getOrElse(position) { SeatMode.OFF }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.spinnerPassengerSeat.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.passengerSeatMode = seatModes.getOrElse(position) { SeatMode.OFF }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        // Safety switches
        binding.switchConfirmUnlock.setOnCheckedChangeListener { _, isChecked ->
            prefs.confirmUnlock = isChecked
        }
        binding.switchConfirmClimate.setOnCheckedChangeListener { _, isChecked ->
            prefs.confirmClimate = isChecked
        }

        // Pin buttons for all 3 widget layouts
        binding.btnPinWidget1x1.setOnClickListener {
            pinWidgetToHomeScreen(
                Climate1x1WidgetProvider::class.java,
                getString(R.string.widget_1x1_name),
            )
        }
        binding.btnPinWidget2x1.setOnClickListener {
            pinWidgetToHomeScreen(
                ClimateHazard2x1WidgetProvider::class.java,
                getString(R.string.widget_2x1_name),
            )
        }
        binding.btnPinWidget4x2.setOnClickListener {
            pinWidgetToHomeScreen(
                Control4x2WidgetProvider::class.java,
                getString(R.string.widget_4x2_name),
            )
        }

        // Direct test buttons (Remote tab)
        binding.btnTestClimateStart.setOnClickListener {
            runVehicleAction(getString(R.string.status_starting_climate)) { vin ->
                val res = api.startClimate(vin, prefs.getClimateStartOptions())
                if (res.success) {
                    prefs.markClimateStarted()
                    RemoteCommandWorker.scheduleClimatePoll(this@MainActivity, step = 0)
                }
                res.message
            }
        }
        binding.btnTestClimateStop.setOnClickListener {
            runVehicleAction(getString(R.string.status_stopping_climate)) { vin ->
                val res = api.stopClimate(vin)
                if (res.success) {
                    prefs.markClimateStopped()
                    RemoteCommandWorker.cancelClimatePolls(this@MainActivity)
                }
                res.message
            }
        }
        binding.btnTestHazardsOn.setOnClickListener {
            runVehicleAction(getString(R.string.status_triggering_hazards)) { vin ->
                api.sendRemoteCommand(vin, RemoteCommandType.HAZARD_ON).message
            }
        }
        binding.btnTestHazardsOff.setOnClickListener {
            runVehicleAction(getString(R.string.status_stopping_hazards)) { vin ->
                api.sendRemoteCommand(vin, RemoteCommandType.HAZARD_OFF).message
            }
        }
        binding.btnTestLock.setOnClickListener {
            runVehicleAction(getString(R.string.status_locking)) { vin ->
                val res = api.sendRemoteCommand(vin, RemoteCommandType.DOOR_LOCK)
                if (res.success) prefs.lockedState = true
                res.message
            }
        }
        binding.btnTestUnlock.setOnClickListener {
            runVehicleAction(getString(R.string.status_unlocking)) { vin ->
                val res = api.sendRemoteCommand(vin, RemoteCommandType.DOOR_UNLOCK)
                if (res.success) prefs.lockedState = false
                res.message
            }
        }
        binding.btnTestRefresh.setOnClickListener {
            runVehicleAction(getString(R.string.status_refreshing)) { vin ->
                val live = api.fetchLiveStatus(vin, wakeVehicle = true)
                prefs.saveLiveStatus(live)
                if (!prefs.isClimateRunning()) {
                    RemoteCommandWorker.cancelClimatePolls(this@MainActivity)
                }
                val lockStr = when (live.locked) {
                    true -> getString(R.string.state_locked)
                    false -> getString(R.string.state_unlocked)
                    null -> "Lock: unknown"
                }
                val climateStr = live.climateStatus ?: "unknown"
                val tempStr = live.currentTempC?.let { " (%.1f°C)".format(it) } ?: ""
                "$lockStr • AC: $climateStr$tempStr"
            }
        }

        // Updates & API watcher buttons (Account tab)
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
                val msg = getString(R.string.toast_api_version_applied, upstream)
                prefs.appendLog(msg)
                refreshUpdateCard()
                refreshLogView()
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
        binding.btnResetApiVersion.setOnClickListener {
            prefs.clientVersionOverride = ""
            val msg = getString(R.string.toast_api_version_reset, VehicleConstants.CLIENT_VERSION)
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

    private fun showTab(tabId: Int, animate: Boolean) {
        activeTabId = tabId
        val signedIn = prefs.isSignedIn()
        val needsSignIn = !signedIn && tabId != R.id.nav_account

        binding.cardSignedOutPrompt.visibility = if (needsSignIn) View.VISIBLE else View.GONE
        binding.tabVehicle.visibility = if (!needsSignIn && tabId == R.id.nav_vehicle) View.VISIBLE else View.GONE
        binding.tabWidgets.visibility = if (!needsSignIn && tabId == R.id.nav_widgets) View.VISIBLE else View.GONE
        binding.tabRemote.visibility = if (!needsSignIn && tabId == R.id.nav_remote) View.VISIBLE else View.GONE
        binding.tabAccount.visibility = if (tabId == R.id.nav_account) View.VISIBLE else View.GONE

        binding.scrollContent.scrollTo(0, 0)

        if (animate) {
            val targetView = when {
                needsSignIn -> binding.cardSignedOutPrompt
                tabId == R.id.nav_vehicle -> binding.tabVehicle
                tabId == R.id.nav_widgets -> binding.tabWidgets
                tabId == R.id.nav_remote -> binding.tabRemote
                else -> binding.tabAccount
            }
            targetView.alpha = 0f
            targetView.animate().alpha(1f).setDuration(140L).start()
        }
    }

    private fun saveCustomVehicleName() {
        val vin = prefs.selectedVin
        if (vin.isBlank()) {
            Toast.makeText(this, R.string.toast_sign_in_first, Toast.LENGTH_SHORT).show()
            return
        }
        val input = binding.etCustomVehicleName.text?.toString()?.trim().orEmpty()
        prefs.setCustomVehicleName(input, vin)
        binding.etCustomVehicleName.clearFocus()

        val active = discoveredVehicles.firstOrNull { it.vin == vin }
        if (active != null) {
            if (discoveredVehicles.size > 1) {
                populateVehicleSpinner(discoveredVehicles, discoveredVehicles.indexOf(active).coerceAtLeast(0))
            }
            updateVehicleDetails(active)
        } else {
            binding.tvVehicleTitle.text = prefs.effectiveVehicleName
            binding.tvVehicleSummary.text = "${prefs.selectedVehicleBrand.displayLabel} • VIN …${vin.takeLast(6)}"
            updateHeaderPill()
        }

        UnifiedWidgetUpdater.updateAllWidgets(this)
        val toastText = if (input.isBlank()) {
            getString(R.string.toast_vehicle_name_reset, prefs.effectiveVehicleName)
        } else {
            getString(R.string.toast_vehicle_name_saved, prefs.effectiveVehicleName)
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
        binding.spinnerDriverSeat.setSelection(seatModes.indexOf(prefs.driverSeatMode).coerceAtLeast(0))
        binding.spinnerPassengerSeat.setSelection(seatModes.indexOf(prefs.passengerSeatMode).coerceAtLeast(0))
        binding.switchConfirmUnlock.isChecked = prefs.confirmUnlock
        binding.switchConfirmClimate.isChecked = prefs.confirmClimate

        isUpdatingThemeUi = true
        val themeBtnId = when (prefs.themeMode) {
            AppThemeMode.DARK -> R.id.btnThemeDark
            AppThemeMode.LIGHT -> R.id.btnThemeLight
            AppThemeMode.SYSTEM -> R.id.btnThemeSystem
        }
        binding.toggleThemeGroup.check(themeBtnId)

        val brandBtnId = when (prefs.brandStyleOverride) {
            BrandStyleOverride.LEXUS -> R.id.btnBrandLexus
            BrandStyleOverride.TOYOTA -> R.id.btnBrandToyota
            BrandStyleOverride.AUTO -> R.id.btnBrandAuto
        }
        binding.toggleBrandStyleGroup.check(brandBtnId)

        binding.switchWidgetMatchTheme.isChecked = prefs.widgetMatchesTheme
        isUpdatingThemeUi = false

        updateSeatSectionVisibility(null)
        updateSignedInUi(prefs.isSignedIn())
        if (prefs.selectedVin.isNotBlank()) {
            binding.etCustomVehicleName.setText(prefs.getCustomVehicleName())
            binding.tvVehicleTitle.text = prefs.effectiveVehicleName
            binding.tvVehicleSummary.text =
                "${prefs.selectedVehicleBrand.displayLabel} • VIN …${prefs.selectedVin.takeLast(6)}"
        }
        refreshUpdateCard()
        refreshLogView()
    }

    private fun updateSeatSectionVisibility(vehicle: VehicleSummary?) {
        val brand = vehicle?.brand ?: prefs.selectedVehicleBrand
        val caps = vehicle?.capabilities ?: prefs.getSavedCapabilities()
        val showSeats = brand == VehicleBrand.LEXUS || caps.hasSeatControls
        binding.sectionSeatClimate.visibility = if (showSeats) View.VISIBLE else View.GONE
    }

    private fun populateVehicleSpinner(vehicles: List<VehicleSummary>, selectedIndex: Int) {
        val labels = vehicles.map { v ->
            val custom = prefs.getCustomVehicleName(v.vin)
            val title = custom.ifBlank { v.displayName }
            val year = v.modelYear?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            val reg = v.registrationNumber?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            buildList {
                add(title)
                add(v.brand.displayLabel)
                if (year != null && !title.contains(year)) add(year)
                if (reg != null) add(reg)
            }.joinToString(" • ")
        }
        val adapter = ArrayAdapter(
            this,
            R.layout.item_spinner_selected,
            labels,
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        isPopulatingVehicleSpinner = true
        binding.spinnerVehicles.adapter = adapter
        binding.spinnerVehicles.setSelection(selectedIndex.coerceIn(0, (vehicles.size - 1).coerceAtLeast(0)), false)
        binding.spinnerVehicles.post { isPopulatingVehicleSpinner = false }
    }

    private fun loadVehicles(silent: Boolean, switchToVehicleTab: Boolean = false) {
        if (!silent) {
            setBusy(true, getString(R.string.status_loading_vehicles))
        }
        lifecycleScope.launch {
            try {
                val vehicles = api.getVehicles()
                discoveredVehicles = vehicles
                if (vehicles.isEmpty()) {
                    binding.spinnerVehicles.visibility = View.GONE
                    binding.tvVehicleTitle.visibility = View.VISIBLE
                    setBusy(false, getString(R.string.status_no_vehicles))
                    updateSignedInUi(true)
                    return@launch
                }

                val savedIndex = vehicles.indexOfFirst { it.vin == prefs.selectedVin }.coerceAtLeast(0)
                val multiCar = vehicles.size > 1
                binding.spinnerVehicles.visibility = if (multiCar) View.VISIBLE else View.GONE
                binding.tvVehicleTitle.visibility = if (multiCar) View.GONE else View.VISIBLE
                if (multiCar) {
                    populateVehicleSpinner(vehicles, savedIndex)
                }

                val active = vehicles[savedIndex]
                prefs.saveSelectedVehicle(active)
                binding.etCustomVehicleName.setText(prefs.getCustomVehicleName(active.vin))
                updateVehicleDetails(active)

                updateSignedInUi(true)
                setBusy(false, getString(R.string.status_connected, prefs.effectiveVehicleName))
                prefs.appendLog(
                    "Loaded ${vehicles.size} vehicle(s); selected ${prefs.effectiveVehicleName} (${active.brand.displayLabel})",
                )
                UnifiedWidgetUpdater.updateAllWidgets(this@MainActivity)

                val targetTab = if (switchToVehicleTab) R.id.nav_vehicle else activeTabId
                if (maybeRecreateForBrandChange(targetTabId = targetTab)) {
                    return@launch
                }
                if (switchToVehicleTab) {
                    binding.bottomNav.selectedItemId = R.id.nav_vehicle
                }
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
        binding.tvVehicleTitle.text = prefs.effectiveVehicleName
        updateSeatSectionVisibility(vehicle)

        val caps = vehicle.capabilities
        val supported = buildList {
            if (caps.climate) add("Climate")
            if (caps.doorLockUnlock) add("Lock/Unlock")
            if (caps.hazardLights) add("Hazards")
            if (caps.frontDefroster) add("Front Defrost")
            if (caps.rearDefogger) add("Rear Defog")
            if (caps.steeringHeater) add("Steering Heater")
            if (caps.driverSeatHeater || caps.passengerSeatHeater) add("Seat Heaters")
            if (caps.driverSeatVentilation || caps.passengerSeatVentilation) add("Seat Ventilation")
        }
        val capText = if (supported.isEmpty()) {
            getString(R.string.caps_fallback)
        } else {
            supported.joinToString(" • ")
        }
        val meta = buildList {
            add(vehicle.brand.displayLabel)
            vehicle.modelYear?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let { add(it) }
            vehicle.registrationNumber?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let { add(it) }
            add("VIN …${vehicle.vin.takeLast(6)}")
        }.joinToString(" • ")

        binding.tvVehicleSummary.text = "$meta\n$capText"
        updateHeaderPill()
    }

    private fun updateHeaderPill() {
        val signedIn = prefs.isSignedIn() && prefs.selectedVin.isNotBlank()
        binding.tvHeaderVehiclePill.text = if (signedIn) {
            prefs.effectiveVehicleName
        } else {
            "${appliedBrand.displayLabel} EU"
        }
    }

    private fun runVehicleAction(progressText: String, block: suspend (String) -> String) {
        val vin = prefs.selectedVin
        if (!prefs.isSignedIn() || vin.isBlank()) {
            Toast.makeText(this, R.string.toast_sign_in_first, Toast.LENGTH_SHORT).show()
            return
        }
        setBusy(true, progressText)
        lifecycleScope.launch {
            try {
                val resultMsg = block(vin)
                prefs.lastStatusMessage = resultMsg
                prefs.appendLog(resultMsg)
                setBusy(false, resultMsg)
                UnifiedWidgetUpdater.updateAllWidgets(this@MainActivity)
                Toast.makeText(this@MainActivity, resultMsg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                val err = e.message ?: "Command failed"
                prefs.appendLog("Error: $err")
                setBusy(false, err)
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun pinWidgetToHomeScreen(providerClass: Class<*>, widgetLabel: String) {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, providerClass)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetManager.isRequestPinAppWidgetSupported) {
            val accepted = appWidgetManager.requestPinAppWidget(provider, null, null)
            if (!accepted) {
                Toast.makeText(
                    this,
                    getString(R.string.toast_pin_manual, widgetLabel),
                    Toast.LENGTH_LONG,
                ).show()
            }
        } else {
            Toast.makeText(
                this,
                getString(R.string.toast_pin_manual, widgetLabel),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun updateSignedInUi(signedIn: Boolean) {
        binding.btnSignOut.visibility = if (signedIn) View.VISIBLE else View.GONE
        binding.tvAccountBadge.text = if (signedIn) {
            getString(R.string.badge_signed_in, prefs.getEmail(), prefs.selectedVehicleBrand.displayLabel)
        } else {
            getString(R.string.badge_signed_out)
        }
        updateHeaderPill()
        showTab(activeTabId, animate = false)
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
        binding.tvVersionInfo.text = getString(
            R.string.update_version_summary,
            installedVersion,
            activeApiVersion,
        )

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
            val banner = getString(R.string.update_available_banner, available.versionName)
            binding.tvUpdateStatus.text = if (firstLine != null) "$banner — $firstLine" else banner
            binding.btnDownloadUpdate.visibility = View.VISIBLE
            binding.btnDownloadUpdate.text = getString(R.string.btn_download_update, available.versionName)
        } else if (upstreamNewer) {
            binding.tvUpdateStatus.text = getString(R.string.upstream_api_changed, upstream)
            binding.btnDownloadUpdate.visibility = View.GONE
        } else {
            binding.tvUpdateStatus.text = getString(R.string.update_up_to_date)
            binding.btnDownloadUpdate.visibility = View.GONE
        }

        if (upstreamNewer) {
            binding.btnApplyApiVersion.visibility = View.VISIBLE
            binding.btnApplyApiVersion.text = getString(R.string.btn_apply_api_version, upstream)
        } else {
            binding.btnApplyApiVersion.visibility = View.GONE
        }

        binding.btnResetApiVersion.visibility =
            if (prefs.clientVersionOverride.isNotBlank()) View.VISIBLE else View.GONE
    }

    private fun checkForUpdatesNow(silent: Boolean) {
        if (!silent) {
            setBusy(true, getString(R.string.status_checking_updates))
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
                res.appUpdate != null -> getString(R.string.update_available_banner, res.appUpdate.versionName)
                res.upstreamClientVersionNewer && res.upstreamClientVersion != null ->
                    getString(R.string.upstream_api_changed, res.upstreamClientVersion)
                res.error != null -> res.error
                else -> getString(R.string.update_up_to_date)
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
            Toast.makeText(this, R.string.toast_allow_unknown_apps, Toast.LENGTH_LONG).show()
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName"),
            )
            startActivity(settingsIntent)
            return
        }

        setBusy(true, getString(R.string.status_downloading_update, info.versionName))
        binding.btnDownloadUpdate.isEnabled = false
        lifecycleScope.launch {
            try {
                val apkFile = AppUpdateDownloader.downloadApk(
                    this@MainActivity,
                    info.downloadUrl,
                    info.assetName,
                )
                prefs.appendLog("Downloaded ${info.assetName}, launching installer")
                setBusy(false, getString(R.string.update_available_banner, info.versionName))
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
            getString(R.string.log_empty)
        } else {
            logs.joinToString("\n")
        }
    }

    companion object {
        private const val STATE_ACTIVE_TAB = "active_tab"
    }
}
