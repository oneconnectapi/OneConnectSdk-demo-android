package com.oneconnect.demoapp.activities

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.oneconnect.demoapp.R
import com.oneconnect.demoapp.databinding.ActivityMainBinding
import io.nowcrypto.sdk.NowCrypto
import io.nowcrypto.sdk.NowCryptoListener
import io.nowcrypto.sdk.PaymentResultListener
import io.nowcrypto.sdk.remote.subscription.ActiveSubscriptionResult
import top.oneconnectapi.app.OneConnectServer
import top.oneconnectapi.app.activities.DisconnectVPN
import top.oneconnectapi.app.api.OneConnect
import top.oneconnectapi.app.api.ServerResponseListener

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var selectedServer: OneConnectServer? = null
    private var vpnStatus: String? = "DISCONNECTED"
    private lateinit var adView: AdView

    // Synchronization Flags
    private var isOneConnectLoaded = false
    private var isNowCryptoLoaded = false
    private lateinit var oneConnect: OneConnect

    private val serverListLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val selectedServer: OneConnectServer? =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        result.data?.getParcelableExtra("selectedServer", OneConnectServer::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        result.data?.getParcelableExtra("selectedServer")
                    }

                this.selectedServer = selectedServer
                binding.tvCountryName.text = selectedServer?.country
                Glide.with(binding.ivFlag.context)
                    .load(selectedServer?.flagUrl)
                    .placeholder(R.drawable.ic_baseline_location_on_24)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(binding.ivFlag)

                prepareVpn()
            }
        }

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                startVpnConnection()
            } else {
                Toast.makeText(this, "VPN permission denied", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.layout) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }

        val filter = IntentFilter("top.oneconnectapi.app.VPN_STATS")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(broadcastReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(broadcastReceiver, filter)
        }

        // --- OneConnect (Loads once here) ---
        oneConnect = OneConnect()
        oneConnect.initialize(this, "place_your_key_her")

        oneConnect.fetch(object : ServerResponseListener {
            override fun onSuccess(
                freeServersList: ArrayList<OneConnectServer>,
                premiumServersList: ArrayList<OneConnectServer>
            ) {
                if (freeServersList.isNotEmpty()) {
                    selectedServer = freeServersList.random()
                    binding.tvCountryName.text = selectedServer?.country
                    Glide.with(binding.ivFlag.context)
                        .load(selectedServer?.flagUrl)
                        .placeholder(R.drawable.ic_baseline_location_on_24)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .into(binding.ivFlag)
                }

                binding.btnServerList.setOnClickListener {
                    val intent = Intent(this@MainActivity, ServerListActivity::class.java)
                    intent.putParcelableArrayListExtra("freeServers", freeServersList)
                    intent.putParcelableArrayListExtra("proServers", premiumServersList)
                    serverListLauncher.launch(intent)
                }

                isOneConnectLoaded = true
                checkLoadingStatus()
            }

            override fun onFailure(e: Exception?) {
                Log.e("OneConnectServer", "Failed to fetch servers", e)
                isOneConnectLoaded = true // Unfreeze UI even if it fails
                checkLoadingStatus()
            }
        })

        binding.btnConnect.setOnClickListener {
            if (vpnStatus == "DISCONNECTED") prepareVpn() else disconnectVPN()
        }

        binding.tvPrivacyPolicy.setOnClickListener {
            val intent = Intent(this, WebViewActivity::class.java)
            intent.putExtra("url", "https://developer.oneconnect.top/privacy/")
            startActivity(intent)
        }

        binding.cpIndicator.isIndeterminate = true

        adView = AdView(this).apply {
            adUnitId = "ca-app-pub-3940256099942544/9214589741"
            setAdSize(AdSize.BANNER)
        }
        binding.adContainer.addView(adView)
        val adRequest = AdRequest.Builder().build()
        adView.loadAd(adRequest)

        NowCrypto.init("public_test_Qa38pWs3maJ48zHvhyQO1f6xJIExRARSyW4aaCYQJ9pszxzfyJCzWHdpGyK6MK8x")

        binding.btnUpgrade.setOnClickListener {
            NowCrypto.getSubscriptionRequestToken(this,
                "secret_test_cWjRSEg9klcoPzeh5GYdURFzAqRTp1L8UN6RgYLrtwCle81Z1VADRTCBytLeDwmr",
                5.4, "USDT", "TRC20", "sub_N3XVA16U4ZZX", object : NowCryptoListener<String> {
                    override fun onSuccess(data: String) {
                        NowCrypto.launchPayment(
                            context = this@MainActivity,
                            paymentRequestToken = data,
                            listener = object : PaymentResultListener {
                                override fun onSuccess(transactionId: String) {
                                    Toast.makeText(this@MainActivity, "You are now subscribed!", Toast.LENGTH_SHORT).show()
                                    isPremium()
                                }
                                override fun onFailure(errorMessage: String) {
                                    Toast.makeText(this@MainActivity, errorMessage, Toast.LENGTH_SHORT).show()
                                }
                                override fun onCancelled() {
                                    Toast.makeText(this@MainActivity, "Canceled", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                    override fun onError(message: String) {
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                    }
                })
        }
    }

    override fun onResume() {
        super.onResume()
        adView.resume()

        // Prepare UI loading state
        binding.cpIndicator.visibility = View.VISIBLE
        binding.lytMain.visibility = View.INVISIBLE
        isNowCryptoLoaded = false

        // --- NowCrypto (Checks every time the user returns) ---
        NowCrypto.queryActiveSubscription(this, object : NowCryptoListener<ActiveSubscriptionResult> {
            override fun onSuccess(data: ActiveSubscriptionResult) {

                if (data.hasActiveSubscription) {
                    isPremium()
                } else {
                    isNotPremium()
                }
                isNowCryptoLoaded = true
                checkLoadingStatus()
            }

            override fun onError(message: String) {
                Log.e("NowCrypto", "Failed to check premium status: $message")
                isNowCryptoLoaded = true // Unfreeze UI even if call fails
                checkLoadingStatus()
            }
        })
    }

    /**
     * Checks if both requirements are fulfilled before revealing the layout.
     */
    private fun checkLoadingStatus() {
        if (isOneConnectLoaded && isNowCryptoLoaded) {
            binding.cpIndicator.visibility = View.GONE
            binding.lytMain.visibility = View.VISIBLE
        }
    }

    private fun isPremium() {
        binding.adContainer.visibility = View.INVISIBLE
        binding.btnUpgrade.visibility = View.GONE
        binding.tvVersion.text = "Pro Version"
        Status.isPremium = true
    }

    private fun isNotPremium() {
        binding.adContainer.visibility = View.VISIBLE
        binding.btnUpgrade.visibility = View.VISIBLE
        binding.tvVersion.text = "Free Version"
        Status.isPremium = false
    }

    private fun prepareVpn() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpnConnection()
        }
    }

    private fun startVpnConnection() {
        Toast.makeText(this, "Starting VPN connection...", Toast.LENGTH_SHORT).show()
        if (selectedServer == null) return

        oneConnect.startVpn(selectedServer!!.id, selectedServer!!.country)
    }

    val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            try {
                updateUIState(intent?.getStringExtra("state"))
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                var duration = intent?.getStringExtra("duration") ?: "00:00:00"
                var byteIn = intent?.getStringExtra("byteIn") ?: "0.0 mB/s"
                var byteOut = intent?.getStringExtra("byteOut") ?: "0.0 mB/s"

                binding.tvTimer.text = duration
                binding.tvDownload.text = getString(R.string.download_speed, byteIn)
                binding.tvUpload.text =  getString(R.string.upload_speed, byteOut)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun updateUIState(vpnStatus: String?) {
        this.vpnStatus = vpnStatus
        when (vpnStatus) {
            "VPN_GENERATE_CONFIG" -> binding.tvConnectionStatus.text = "Generating VPN configuration..."
            "WAIT" -> binding.tvConnectionStatus.text = "Waiting..."
            "AUTH" -> binding.tvConnectionStatus.text = "Authenticating..."
            "GET_CONFIG" -> binding.tvConnectionStatus.text = "Getting configuration..."
            "ASSIGN_IP" -> binding.tvConnectionStatus.text = "Assigning IP address..."
            "RECONNECTING" -> binding.tvConnectionStatus.text = "Reconnecting..."
            "TCP_CONNECT" -> binding.tvConnectionStatus.text = "Connecting (TCP)..."
            "RESOLVE" -> binding.tvConnectionStatus.text = "Resolving host..."
            "NOPROCESS" -> binding.tvConnectionStatus.text = "No process..."
            "AUTH_FAILED" -> binding.tvConnectionStatus.text = "Authentication failed"
            "NONETWORK" -> binding.tvConnectionStatus.text = "No network..."
            "DISCONNECTED" -> {
                binding.tvTimer.visibility = View.GONE
                binding.ivPower.visibility = View.VISIBLE
                binding.tvConnectionStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_baseline_signal_cellular_alt_24_off, 0)
                binding.tvConnectionStatus.text = "Disconnected"
            }
            "EXITING" -> binding.tvConnectionStatus.text = "Exiting..."
            "CONNECTED" -> {
                binding.tvTimer.visibility = View.VISIBLE
                binding.ivPower.visibility = View.GONE
                binding.tvConnectionStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_baseline_signal_cellular_alt_24, 0)
                binding.tvConnectionStatus.text = "Connected"
            }
        }
    }

    private fun disconnectVPN() {
        val intent = Intent(this, DisconnectVPN::class.java)
        startActivity(intent)
    }

    public override fun onDestroy() {
        adView.destroy()
        super.onDestroy()
        try {
            unregisterReceiver(broadcastReceiver)
        } catch (e: IllegalArgumentException) {
            Log.w("ReceiverLifecycle", "broadcastReceiver not registered: " + e.message)
        }
    }

    override fun onPause() {
        adView.pause()
        super.onPause()
    }
}

object Status {
    var isPremium = false
}