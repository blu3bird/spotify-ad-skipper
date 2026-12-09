package com.spotify.adskipper

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

/**
 * Main activity for permission setup and status display.
 * Provides a checklist interface guiding users through required setup steps.
 *
 * This activity manages three critical permissions:
 * 1. Notification Listener Access - Required to detect Spotify advertisements
 * 2. Shizuku Permission - Required to force-stop Spotify process
 * 3. Battery Optimization Exemption - Required to keep service active
 */
class MainActivity : AppCompatActivity() {
    private var hasRequestedNotificationPermission = false

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { isGranted ->
            if (isGranted) {
                updateUIStatus()
            }
        }

    private val shizukuPermissionListener =
        rikka.shizuku.Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    android.util.Log.d(TAG, "Shizuku permission granted")
                    updateUIStatus()
                } else {
                    android.util.Log.w(TAG, "Shizuku permission denied")
                    Toast
                        .makeText(
                            this,
                            "Shizuku permission denied",
                            Toast.LENGTH_SHORT,
                        ).show()
                    updateUIStatus()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Register Shizuku permission callback
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)

        // Set up button click listeners
        findViewById<Button>(R.id.btnNotificationAccess).setOnClickListener {
            requestNotificationAccess()
        }

        findViewById<Button>(R.id.btnShizukuPermission).setOnClickListener {
            requestShizukuPermission()
        }

        findViewById<Button>(R.id.btnBatteryOptimization).setOnClickListener {
            requestBatteryOptimizationExemption()
        }

        findViewById<Button>(R.id.btnSaveKeyword).setOnClickListener {
            AdSkipPreferences.setKeyword(this, findViewById<EditText>(R.id.keywordInput).text.toString())
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        }

        findViewById<SwitchCompat>(R.id.switchAdSkipEnabled).setOnCheckedChangeListener { _, isChecked ->
            AdSkipPreferences.setServiceEnabled(this, isChecked)
            updateUIStatus()
        }

        // Check and display initial permission status
        updateUIStatus()
    }

    override fun onResume() {
        super.onResume()
        // Refresh permission status when returning from settings
        updateUIStatus()
    }

    override fun onDestroy() {
        // Unregister Shizuku permission callback
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        super.onDestroy()
    }

    // ========== Permission Checking Methods ==========

    /**
     * Checks if notification listener access is granted.
     *
     * Uses NotificationManagerCompat to check if this app is enabled
     * as a notification listener service.
     *
     * @return true if notification access is granted, false otherwise
     */
    fun checkNotificationAccess(): Boolean {
        val enabledListeners =
            Settings.Secure.getString(
                contentResolver,
                "enabled_notification_listeners",
            )
        val packageName = packageName
        return enabledListeners?.contains(packageName) == true
    }

    /**
     * Checks the current Shizuku service status and permission state.
     *
     * Returns one of four possible states:
     * - RUNNING_AND_GRANTED: Shizuku is running and permission is granted
     * - RUNNING_NOT_GRANTED: Shizuku is running but permission not granted
     * - NOT_RUNNING: Shizuku service is not running
     * - NOT_INSTALLED: Shizuku app is not installed
     *
     * @return ShizukuStatus enum indicating current state
     */
    fun checkShizukuStatus(): ShizukuStatus =
        when {
            !ShizukuController.isShizukuAvailable() -> {
                // Check if Shizuku app is installed
                try {
                    packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
                    ShizukuStatus.NOT_RUNNING
                } catch (e: PackageManager.NameNotFoundException) {
                    ShizukuStatus.NOT_INSTALLED
                }
            }

            !ShizukuController.checkShizukuPermission() -> {
                ShizukuStatus.RUNNING_NOT_GRANTED
            }

            else -> {
                ShizukuStatus.RUNNING_AND_GRANTED
            }
        }

    /**
     * Checks if battery optimization is disabled for this app.
     *
     * Battery optimization exemption is critical for keeping the
     * SpotifyAdListener service active, especially on Samsung devices
     * with aggressive battery management.
     *
     * @return true if battery optimization is disabled (exempted), false otherwise
     */
    fun checkBatteryOptimization(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            return powerManager.isIgnoringBatteryOptimizations(packageName)
        }
        // Battery optimization doesn't exist before Android M
        return true
    }

    // ========== UI Update Methods ==========

    /**
     * Updates all UI status indicators based on current permission states.
     *
     * This method:
     * - Updates checkmark/cross icons for each permission
     * - Updates Shizuku status text
     * - Enables/disables buttons based on current status
     * - Updates overall status message
     */
    fun updateUIStatus() {
        // Check all permission states
        val notificationGranted = checkNotificationAccess()
        val shizukuStatus = checkShizukuStatus()
        val batteryOptimized = checkBatteryOptimization()
        val shizukuGranted = shizukuStatus == ShizukuStatus.RUNNING_AND_GRANTED

        val allGranted = notificationGranted && shizukuGranted && batteryOptimized
        val serviceEnabled = AdSkipPreferences.isServiceEnabled(this)
        val prerequisitesMet = notificationGranted && shizukuGranted
        val serviceActive = serviceEnabled && prerequisitesMet

        val btnNotif = findViewById<Button>(R.id.btnNotificationAccess)
        val badgeNotif = findViewById<TextView>(R.id.badgeNotificationStatus)
        if (notificationGranted) {
            btnNotif.visibility = View.GONE
            badgeNotif.text = "✓ Granted"
            badgeNotif.setBackgroundResource(R.drawable.bg_badge_granted)
            badgeNotif.setTextColor(ContextCompat.getColor(this, R.color.spotify_green_bright))
        } else {
            btnNotif.visibility = View.VISIBLE
            btnNotif.isEnabled = true
            badgeNotif.text = "Required"
            badgeNotif.setBackgroundResource(R.drawable.bg_badge_pending)
            badgeNotif.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
        }

        val btnShizuku = findViewById<Button>(R.id.btnShizukuPermission)
        val badgeShizuku = findViewById<TextView>(R.id.badgeShizukuStatus)
        val tvShizukuStatus = findViewById<TextView>(R.id.tvShizukuStatus)

        tvShizukuStatus.text =
            when (shizukuStatus) {
                ShizukuStatus.RUNNING_AND_GRANTED -> getString(R.string.shizuku_running_and_granted)
                ShizukuStatus.RUNNING_NOT_GRANTED -> getString(R.string.shizuku_running_not_granted)
                ShizukuStatus.NOT_RUNNING -> getString(R.string.shizuku_not_running)
                ShizukuStatus.NOT_INSTALLED -> getString(R.string.shizuku_not_installed)
            }

        if (shizukuGranted) {
            btnShizuku.visibility = View.GONE
            badgeShizuku.text = "✓ Authorized"
            badgeShizuku.setBackgroundResource(R.drawable.bg_badge_granted)
            badgeShizuku.setTextColor(ContextCompat.getColor(this, R.color.spotify_green_bright))
        } else {
            btnShizuku.visibility = View.VISIBLE
            badgeShizuku.text = "Required"
            badgeShizuku.setBackgroundResource(R.drawable.bg_badge_pending)
            badgeShizuku.setTextColor(ContextCompat.getColor(this, R.color.status_warning))

            when (shizukuStatus) {
                ShizukuStatus.NOT_INSTALLED -> {
                    btnShizuku.isEnabled = true
                    btnShizuku.text = getString(R.string.install_shizuku_app)
                }

                ShizukuStatus.NOT_RUNNING -> {
                    btnShizuku.isEnabled = true
                    btnShizuku.text = getString(R.string.open_shizuku_app)
                }

                ShizukuStatus.RUNNING_NOT_GRANTED -> {
                    btnShizuku.isEnabled = true
                    btnShizuku.text = getString(R.string.grant_shizuku_permission)
                }

                else -> {
                    btnShizuku.isEnabled = false
                }
            }
        }

        val btnBattery = findViewById<Button>(R.id.btnBatteryOptimization)
        val badgeBattery = findViewById<TextView>(R.id.badgeBatteryStatus)
        if (batteryOptimized) {
            btnBattery.visibility = View.GONE
            badgeBattery.text = "✓ Unrestricted"
            badgeBattery.setBackgroundResource(R.drawable.bg_badge_granted)
            badgeBattery.setTextColor(ContextCompat.getColor(this, R.color.spotify_green_bright))
        } else {
            btnBattery.visibility = View.VISIBLE
            btnBattery.isEnabled = true
            badgeBattery.text = "Recommended"
            badgeBattery.setBackgroundResource(R.drawable.bg_badge_pending)
            badgeBattery.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
        }

        val adSkipSwitch = findViewById<SwitchCompat>(R.id.switchAdSkipEnabled)
        if (adSkipSwitch.isChecked != serviceEnabled) {
            adSkipSwitch.isChecked = serviceEnabled
        }
        adSkipSwitch.isEnabled = prerequisitesMet

        findViewById<ImageView>(R.id.ivServiceStatus).setImageResource(
            if (serviceActive) R.drawable.ic_check else R.drawable.ic_cross,
        )
        findViewById<TextView>(R.id.tvServiceStatus).text =
            when {
                !prerequisitesMet -> getString(R.string.service_status_waiting_permissions)
                serviceEnabled -> getString(R.string.service_status_active)
                else -> getString(R.string.service_status_paused)
            }

        val tvHeroBadge = findViewById<TextView>(R.id.tvHeroBadge)
        val tvHeroTitle = findViewById<TextView>(R.id.tvHeroTitle)
        val tvHeroDesc = findViewById<TextView>(R.id.tvHeroDesc)

        when {
            !prerequisitesMet -> {
                tvHeroBadge.text = getString(R.string.hero_badge_setup)
                tvHeroBadge.setBackgroundResource(R.drawable.bg_badge_pending)
                tvHeroBadge.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
                tvHeroTitle.text = getString(R.string.hero_title_setup)
                tvHeroDesc.text = getString(R.string.hero_desc_setup)
            }

            !serviceEnabled -> {
                tvHeroBadge.text = getString(R.string.hero_badge_paused)
                tvHeroBadge.setBackgroundResource(R.drawable.bg_badge_pending)
                tvHeroBadge.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
                tvHeroTitle.text = getString(R.string.hero_title_paused)
                tvHeroDesc.text = getString(R.string.hero_desc_paused)
            }

            else -> {
                tvHeroBadge.text = getString(R.string.hero_badge_active)
                tvHeroBadge.setBackgroundResource(R.drawable.bg_badge_granted)
                tvHeroBadge.setTextColor(ContextCompat.getColor(this, R.color.spotify_green_bright))
                tvHeroTitle.text = getString(R.string.hero_title_active)
                tvHeroDesc.text =
                    if (batteryOptimized) {
                        getString(R.string.hero_desc_active)
                    } else {
                        getString(R.string.hero_desc_active_battery_warn)
                    }
            }
        }

        val legacyStatus = findViewById<TextView>(R.id.tvStatusMessage)
        if (legacyStatus != null) {
            legacyStatus.text = if (allGranted) getString(R.string.status_complete) else getString(R.string.status_incomplete)
        }

        val ivNotifStatus = findViewById<ImageView>(R.id.ivNotificationStatus)
        if (ivNotifStatus != null) {
            ivNotifStatus.setImageResource(if (notificationGranted) R.drawable.ic_check else R.drawable.ic_cross)
        }
        val ivShizuku = findViewById<ImageView>(R.id.ivShizukuStatus)
        if (ivShizuku != null) {
            ivShizuku.setImageResource(if (shizukuGranted) R.drawable.ic_check else R.drawable.ic_cross)
        }
        val ivBattery = findViewById<ImageView>(R.id.ivBatteryStatus)
        if (ivBattery != null) {
            ivBattery.setImageResource(if (batteryOptimized) R.drawable.ic_check else R.drawable.ic_cross)
        }

        findViewById<EditText>(R.id.keywordInput).setText(AdSkipPreferences.getKeyword(this))

        findViewById<TextView>(R.id.tvStatTotal).text = AdSkipStats.getTotalSkips(this).toString()
        findViewById<TextView>(R.id.tvStatToday).text = AdSkipStats.getSkipsToday(this).toString()
        findViewById<TextView>(R.id.tvStatWeek).text = AdSkipStats.getSkipsThisWeek(this).toString()
        findViewById<TextView>(R.id.tvStatTimeSaved).text =
            getString(R.string.stats_time_saved_format, AdSkipStats.getFormattedTimeSaved(this))
    }

    // ========== Permission Request Methods ==========

    /**
     * Opens system settings to allow user to grant notification listener access.
     *
     * Navigates to ACTION_NOTIFICATION_LISTENER_SETTINGS where the user
     * can enable SpotifyAdListener in the notification access list.
     */
    fun requestNotificationAccess() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        startActivity(intent)
    }

    /**
     * Requests Shizuku API permission from the user.
     *
     * Shows a system dialog requesting permission to use Shizuku API.
     * The result will be delivered to the registered permission listener.
     *
     * Note: Shizuku service must be running for this to work.
     */
    fun requestShizukuPermission() {
        when (checkShizukuStatus()) {
            ShizukuStatus.RUNNING_NOT_GRANTED -> {
                rikka.shizuku.Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }

            ShizukuStatus.NOT_RUNNING -> {
                val launchIntent = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                if (launchIntent != null) {
                    startActivity(launchIntent)
                } else {
                    openShizukuWebsite()
                }
            }

            ShizukuStatus.NOT_INSTALLED -> {
                openShizukuWebsite()
            }

            ShizukuStatus.RUNNING_AND_GRANTED -> {
            }
        }
    }

    private fun openShizukuWebsite() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app"))
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open browser", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Opens system settings to request battery optimization exemption.
     *
     * Navigates to ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS where
     * the user can disable battery optimization for this app.
     *
     * Only available on Android M (API 23) and above.
     */
    fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent =
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName"),
                )
            startActivity(intent)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1001
    }
}
