package com.gittoducko.daikinlive

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var body: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private var refreshing = false
    private var token: JSONObject? = null

    private lateinit var defrostCard: TextView
    private var defrostStateKnown = false
    private var defrostActive = false
    private var defrostStartedAtMs: Long? = null
    private var lastDefrostText = "Last defrost: not recorded this session"

    private val defrostTimerRunnable = object : Runnable {
        override fun run() {
            if (!isFinishing && ::defrostCard.isInitialized) {
                renderDefrostCard()
                handler.postDelayed(this, 1000)
            }
        }
    }
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .build()


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = loadToken()
        render()
        if (token != null) loadDevices()
    }

    override fun onResume() {
        super.onResume()
        if (::defrostCard.isInitialized) {
            handler.removeCallbacks(defrostTimerRunnable)
            handler.postDelayed(defrostTimerRunnable, 1000)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(defrostTimerRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        window.statusBarColor = Color.rgb(15, 23, 42)
        window.navigationBarColor = Color.rgb(15, 23, 42)
        window.decorView.systemUiVisibility = 0

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(16))
            setBackgroundColor(Color.rgb(15, 23, 42))
        }
        val title = TextView(this).apply {
            text = "Daikin Live"
            textSize = 29f; setTextColor(Color.rgb(241, 245, 249)); typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "SYSTEM OVERVIEW · Tap Refresh for live readings"
            textSize = 13f; setTextColor(Color.rgb(148, 163, 184)); setPadding(0, dp(4), 0, dp(12))
        }
        status = TextView(this).apply { text = "Ready"; textSize = 13f; setTextColor(Color.rgb(45, 212, 191)); setPadding(0, dp(4), 0, dp(8)) }
        progress = ProgressBar(this).apply { visibility = View.GONE; isIndeterminate = true }
        root.addView(title); root.addView(subtitle); root.addView(status); root.addView(progress)

        val scroller = ScrollView(this)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroller.addView(body)
        root.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        if (token == null) showLogin() else showDashboardShell()
    }

    private fun showLogin() {
        body.removeAllViews()
        body.addView(label("Connect your Daikin account"))
        body.addView(label("Credentials are sent directly to Daikin's sign-in service and are not saved by this app. Authentication tokens are stored locally on this phone."))
        emailInput = EditText(this).apply {
            hint = "Daikin account email"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
            setTextColor(Color.rgb(241, 245, 249))
            setHintTextColor(Color.rgb(148, 163, 184))
            backgroundTintList = ColorStateList.valueOf(Color.rgb(45, 212, 191))
        }
        passwordInput = EditText(this).apply {
            hint = "Daikin password"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            setSelectAllOnFocus(false)
            setTextColor(Color.rgb(241, 245, 249))
            setHintTextColor(Color.rgb(148, 163, 184))
            backgroundTintList = ColorStateList.valueOf(Color.rgb(45, 212, 191))
        }
        body.addView(emailInput, marginParams())
        body.addView(passwordInput, marginParams())
        val login = Button(this).apply { text = "Connect"; setOnClickListener { login() } }
        body.addView(login, marginParams())
        body.addView(label("Prototype notice: this uses Daikin's unofficial mobile-app authentication flow. It may stop working if Daikin changes it."))
        status.text = "Not connected"
    }

    private fun showDashboardShell() {
        body.removeAllViews()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(label("INDOOR UNITS"), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(this).apply { text = "Refresh"; setOnClickListener { loadDevices() } })
        row.addView(Button(this).apply {
            text = "Disconnect"
            setOnClickListener {
                handler.removeCallbacks(defrostTimerRunnable)
                clearToken()
                token = null
                render()
            }
        })
        body.addView(row)

        defrostCard = deviceCard("DEFROST STATUS\nWaiting for live outdoor-unit data…")
        body.addView(defrostCard, 0, marginParams())
        renderDefrostCard()
        handler.removeCallbacks(defrostTimerRunnable)
        handler.postDelayed(defrostTimerRunnable, 1000)
    }

    private fun renderDefrostCard() {
        if (!::defrostCard.isInitialized) return

        val statusText = when {
            !defrostStateKnown -> "Status: Unknown / unavailable"
            defrostActive -> {
                val elapsed = defrostStartedAtMs?.let {
                    ((System.currentTimeMillis() - it).coerceAtLeast(0L) / 1000L)
                }
                "Status: DEFROST ACTIVE" +
                    (elapsed?.let { "\nDuration: ${formatDuration(it)}" } ?: "")
            }
            else -> "Status: No defrost reported"
        }

        val outdoorText = lastOutdoorTemperature?.let {
            String.format(java.util.Locale.UK, "%.1f°C", it)
        } ?: "Unavailable"

        defrostCard.text =
            "OUTDOOR UNIT · DEFROST\n$statusText\nOutdoor temperature: $outdoorText\n$lastDefrostText"
        defrostCard.setTextColor(
            if (defrostStateKnown && defrostActive)
                Color.rgb(254, 202, 202)
            else
                Color.rgb(226, 232, 240)
        )
        defrostCard.textSize = 16f
        defrostCard.background = GradientDrawable().apply {
            setColor(if (defrostStateKnown && defrostActive)
                Color.rgb(69, 26, 35) else Color.rgb(30, 41, 59))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), if (defrostStateKnown && defrostActive)
                Color.rgb(248, 113, 113) else Color.rgb(45, 212, 191))
        }
    }

    private var lastOutdoorTemperature: Double? = null

    private fun formatDuration(seconds: Long): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) "${hours}h ${minutes}m ${secs}s"
        else if (minutes > 0) "${minutes}m ${secs}s"
        else "${secs}s"
    }

    private fun updateDefrostFromDevices(devices: JSONArray) {
        var stateFound: Boolean? = null
        var selectedOutdoor: JSONObject? = null
        var selectedSerial = ""

        // Prefer an outdoor-unit record with a serial number, as in the
        // existing defrost monitor. Only use one physical outdoor unit.
        for (i in 0 until devices.length()) {
            val device = devices.optJSONObject(i) ?: continue
            val points = device.optJSONArray("managementPoints") ?: continue

            for (j in 0 until points.length()) {
                val mp = points.optJSONObject(j) ?: continue
                if (mp.optString("managementPointType") != "outdoorUnit") continue

                val serial = firstValue(mp, listOf("serialNumber"))?.toString().orEmpty()
                if (selectedOutdoor == null || (selectedSerial.isBlank() && serial.isNotBlank())) {
                    selectedOutdoor = mp
                    selectedSerial = serial
                }
            }
        }

        val outdoor = selectedOutdoor
        if (outdoor != null) {
            val raw = outdoor.opt("isInDefrostState")
            val value = if (raw is JSONObject) raw.opt("value") else raw
            stateFound = when (value) {
                is Boolean -> value
                is String -> when (value.lowercase()) {
                    "true" -> true
                    "false" -> false
                    else -> null
                }
                else -> null
            }
        }

        // Outdoor air temperature is reported on the indoor climate-control
        // sensory data, not on the outdoor-unit management point.
        var temperature: Double? = null
        search@ for (i in 0 until devices.length()) {
            val device = devices.optJSONObject(i) ?: continue
            val points = device.optJSONArray("managementPoints") ?: continue
            for (j in 0 until points.length()) {
                val mp = points.optJSONObject(j) ?: continue
                if (mp.optString("managementPointType") != "climateControl") continue
                val sensory = mp.optJSONObject("sensoryData")?.optJSONObject("value")
                    ?: continue
                val raw = firstValue(sensory, listOf("outdoorTemperature"))
                val candidate = when (raw) {
                    is Number -> raw.toDouble()
                    is String -> raw.toDoubleOrNull()
                    else -> null
                }
                if (candidate != null) {
                    temperature = candidate
                    break@search
                }
            }
        }

        val now = System.currentTimeMillis()
        lastOutdoorTemperature = temperature

        if (stateFound == true) {
            if (!defrostActive || defrostStartedAtMs == null) {
                defrostStartedAtMs = now
            }
            defrostActive = true
            defrostStateKnown = true
        } else if (stateFound == false) {
            if (defrostActive && defrostStartedAtMs != null) {
                val seconds = ((now - defrostStartedAtMs!!) / 1000L).coerceAtLeast(0L)
                lastDefrostText = "Last defrost: ${formatDuration(seconds)}"
            }
            defrostActive = false
            defrostStartedAtMs = null
            defrostStateKnown = true
        } else {
            // Missing state is not proof that defrost has ended.
            // Preserve the last known state and timer through temporary API gaps.
            if (!defrostStateKnown) {
                defrostActive = false
                defrostStartedAtMs = null
            }
        }

        // Rendering is performed on the main thread after the API response is handled.
    }

    private fun login() {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()
        if (email.isBlank() || password.isBlank()) { status.text = "Enter your Daikin email and password."; return }
        setBusy(true, "Signing in with Daikin…")
        executor.execute {
            try {
                val newToken = authenticate(email, password)
                saveToken(newToken); token = newToken
                runOnUiThread {
                    passwordInput.setText("")
                    showDashboardShell(); renderDefrostCard(); setBusy(false, "Connected · loading devices…")
                    loadDevices()
                }
            } catch (e: Exception) {
                runOnUiThread { setBusy(false, "Sign-in failed: ${friendly(e)}") }
            }
        }
    }

    private fun authenticate(email: String, password: String): JSONObject {
        val verifier = randomUrlSafe(32)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.UTF_8)))
        val state = randomHex(16)
        val authUrl = "https://cdc.daikin.eu/oidc/op/v1.0/$API_KEY/authorize?" + form(mapOf(
            "client_id" to CLIENT_ID, "redirect_uri" to REDIRECT_URI, "response_type" to "code",
            "scope" to SCOPE, "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state))
        val authResponse = request(authUrl)
        val location = authResponse.header("Location") ?: error("Daikin sign-in did not return an authorisation redirect")
        val context = Regex("[?&]context=([^&]+)").find(location)?.groupValues?.get(1)?.let(::decode)
            ?: error("Could not obtain Daikin sign-in context")

        val proxyUrl = "https://id.daikin.eu/cdc/onecta/oidc/proxy.html?context=${enc(context)}&client_id=$CLIENT_ID&mode=login&scope=${enc(SCOPE)}&gig_skipConsent=true"
        val bootParams = form(mapOf("apiKey" to API_KEY, "pageURL" to proxyUrl, "sdk" to "js_latest", "sdkBuild" to "18305", "format" to "json"))
        val boot = request("https://cdc.daikin.eu/accounts.webSdkBootstrap?$bootParams", headers = mapOf("Accept" to "*/*", "Origin" to "https://id.daikin.eu", "Referer" to "https://id.daikin.eu/"))
        val cookies = boot.headers.values("Set-Cookie").mapNotNull { it.substringBefore(';').takeIf(String::isNotBlank) }.toMutableList()
        cookies.add("gig_bootstrap_${API_KEY}=cdc_ver4")
        val cookieHeader = cookies.joinToString("; ")
        val sdk = linkedMapOf(
            "targetEnv" to "jssdk", "include" to "profile,data,emails,subscriptions,preferences,", "APIKey" to API_KEY,
            "source" to "showScreenSet", "sdk" to "js_latest", "authMode" to "cookie",
            "pageURL" to "https://id.daikin.eu/cdc/onecta/oidc/registration-login.html?gig_client_id=$CLIENT_ID",
            "sdkBuild" to "18305", "format" to "json", "loginID" to email, "password" to password,
            "sessionExpiration" to "31536000", "includeUserInfo" to "true", "loginMode" to "standard", "lang" to "en",
            "riskContext" to "{\"b0\":14063,\"b1\":[0,2,2,0],\"b2\":4,\"b3\":[],\"b4\":2,\"b5\":1,\"b6\":\"Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36\",\"b7\":[],\"b8\":\"12:00:00\",\"b9\":0,\"b10\":{\"state\":\"denied\"},\"b11\":false,\"b12\":null,\"b13\":[5,\"402|874|24\",false,true]}"
        )
        val loginResponse = request("https://cdc.daikin.eu/accounts.login", "POST", sdk, mapOf("Content-Type" to "application/x-www-form-urlencoded", "Origin" to "https://id.daikin.eu", "Referer" to "https://id.daikin.eu/", "Cookie" to cookieHeader))
        val loginJson = JSONObject(loginResponse.body)
        val errCode = loginJson.optInt("errorCode", -1)
        if (errCode != 0) error(loginJson.optString("errorMessage", "Daikin rejected the login (code $errCode)"))
        val loginToken = loginJson.optJSONObject("sessionInfo")?.optString("login_token").orEmpty()
        if (loginToken.isBlank()) error("Daikin did not return a login token")

        val continueUrl = "https://cdc.daikin.eu/oidc/op/v1.0/$API_KEY/authorize/continue?" + form(mapOf("context" to context, "login_token" to loginToken))
        val continueResponse = request(continueUrl, headers = mapOf("Cookie" to "$cookieHeader; glt_${API_KEY}=$loginToken", "Referer" to "https://id.daikin.eu/"))
        val redirect = continueResponse.header("Location") ?: error("Daikin did not complete authorisation")
        val returnedState = Regex("[?&]state=([^&]+)").find(redirect)?.groupValues?.get(1)?.let(::decode)
        if (returnedState != null && returnedState != state) error("Daikin sign-in state did not match")
        val code = Regex("[?&]code=([^&]+)").find(redirect)?.groupValues?.get(1)?.let(::decode)
            ?: error("Daikin did not return an authorisation code")
        val clientSecret = BuildConfig.DAIKIN_CLIENT_SECRET
        if (clientSecret.isBlank()) error("Daikin client secret is not configured for this local build.")
        val basic = Base64.getEncoder().encodeToString("$CLIENT_ID:$clientSecret".toByteArray(StandardCharsets.UTF_8))
        val tokenResp = request(TOKEN_ENDPOINT, "POST", mapOf("grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT_URI, "code_verifier" to verifier), mapOf("Content-Type" to "application/x-www-form-urlencoded", "Authorization" to "Basic $basic"))
        val result = JSONObject(tokenResp.body)
        if (result.has("error")) error(result.optString("error_description", result.optString("error")))
        result.put("expires_at", System.currentTimeMillis() / 1000 + result.optLong("expires_in", 3600))
        return result
    }

    private fun loadDevices(silent: Boolean = false) {
        if (refreshing || token == null) return
        refreshing = true
        if (!silent) setBusy(true, "Refreshing live readings…") else status.text = "Refreshing…"
        executor.execute {
            try {
                val t = ensureToken()
                val response = request("$API_BASE/v1/gateway-devices", headers = mapOf("Authorization" to "Bearer ${t.getString("access_token")}", "Accept" to "application/json"))
                val devices = JSONArray(response.body)
                updateDefrostFromDevices(devices)
                val cards = ArrayList<String>()
                val copCards = ArrayList<String>()

                // Monthly heating figures. The API history contains the
                // previous 12 months followed by the current year's months.
                val indoorMonthIndex =
                    12 + java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)

                fun monthlyNumber(
                    root: JSONObject?,
                    monthIndex: Int,
                    vararg path: String
                ): Double? {
                    var node: Any? = root
                    for (key in path) {
                        node = (node as? JSONObject)?.opt(key) ?: return null
                    }
                    val values = node as? JSONArray ?: return null
                    if (monthIndex !in 0 until values.length()) return null
                    return when (val value = values.opt(monthIndex)) {
                        is Number -> value.toDouble()
                        is String -> value.toDoubleOrNull()
                        else -> null
                    }
                }

                fun historyArray(root: JSONObject?, vararg path: String): JSONArray? {
                    var node: Any? = root
                    for (key in path) {
                        node = (node as? JSONObject)?.opt(key) ?: return null
                    }
                    return node as? JSONArray
                }

                fun historyTail(root: JSONObject?, vararg path: String): String {
                    val values = historyArray(root, *path) ?: return "Unavailable"
                    val start = (values.length() - 4).coerceAtLeast(0)
                    return (start until values.length()).joinToString(", ") { index ->
                        val value = values.opt(index)
                        "$index:$value"
                    }.ifBlank { "Empty" }
                }

                fun thermalHistoryMonthIndex(root: JSONObject?, vararg path: String): Int {
                    val values = historyArray(root, *path) ?: return -1
                    // All three monthly histories use the same 24-entry layout:
                    // 12 previous months followed by the current calendar year.
                    // Select the same calendar month used for indoor consumption.
                    return indoorMonthIndex.takeIf { it in 0 until values.length() } ?: -1
                }

                val indoorMonthlyValues = ArrayList<Double>()
                val indoorHistoryLengths = ArrayList<Int>()
                var outdoorThermalHistoryLength = -1
                var outdoorElectricalHistoryLength = -1
                var outdoorThermalIndex = -1
                var outdoorElectricalIndex = -1
                var outdoorThermalTail = "Unavailable"
                var outdoorElectricalTail = "Unavailable"
                val indoorElectricalTails = ArrayList<String>()
                var thermalOutputMonth: Double? = null
                var outdoorElectricalMonth: Double? = null
                var outdoorPointSeen = false

                // The gateway response may repeat the same physical outdoor
                // unit in several device records. Read its history only once.
                for (i in 0 until devices.length()) {
                    val device = devices.optJSONObject(i) ?: continue
                    val mps = device.optJSONArray("managementPoints") ?: continue

                    for (j in 0 until mps.length()) {
                        val mp = mps.optJSONObject(j) ?: continue

                        when (mp.optString("managementPointType")) {
                            "climateControl" -> {
                                val indoorElectricalPath = arrayOf(
                                    "consumptionData", "value", "electrical", "heating", "m"
                                )
                                historyArray(mp, *indoorElectricalPath)?.let {
                                    indoorHistoryLengths.add(it.length())
                                    indoorElectricalTails.add(historyTail(mp, *indoorElectricalPath))
                                }
                                monthlyNumber(
                                    mp, indoorMonthIndex, *indoorElectricalPath
                                )?.let { indoorMonthlyValues.add(it) }
                            }

                            "outdoorUnit" -> {
                                if (!outdoorPointSeen) {
                                    outdoorPointSeen = true
                                    val thermalPath = arrayOf(
                                        "outputData", "value", "thermal", "heating", "m"
                                    )
                                    outdoorThermalHistoryLength =
                                        historyArray(mp, *thermalPath)?.length() ?: -1
                                    outdoorThermalTail = historyTail(mp, *thermalPath)
                                    outdoorThermalIndex = thermalHistoryMonthIndex(mp, *thermalPath)
                                    thermalOutputMonth =
                                        monthlyNumber(mp, outdoorThermalIndex, *thermalPath)

                                    val electricalPath = arrayOf(
                                        "consumptionData", "value", "electrical", "heating", "m"
                                    )
                                    outdoorElectricalHistoryLength =
                                        historyArray(mp, *electricalPath)?.length() ?: -1
                                    outdoorElectricalTail = historyTail(mp, *electricalPath)
                                    outdoorElectricalIndex =
                                        thermalHistoryMonthIndex(mp, *electricalPath)
                                    outdoorElectricalMonth =
                                        monthlyNumber(mp, outdoorElectricalIndex, *electricalPath)
                                }
                            }
                        }
                    }
                }

                val indoorElectricalMonth =
                    indoorMonthlyValues.takeIf { it.isNotEmpty() }?.sum()

                fun kwh(value: Double?): String =
                    value?.let { String.format(java.util.Locale.UK, "%.1f kWh", it) }
                        ?: "Not available"

                fun cop(output: Double?, input: Double?): String =
                    if (output != null && input != null && input > 0.0) {
                        String.format(java.util.Locale.UK, "%.2f", output / input)
                    } else {
                        "Not available"
                    }

                // Keep the thermal-output figure visible on the indoor-unit card,
                // as requested. It is currently sourced from the outdoor-unit history,
                // not from a distinct sum of indoor-unit thermal-output histories.
                copCards.add(
                    "INDOOR-UNIT HEATING COP · MONTHLY" +
                    "\nThermal output: ${kwh(thermalOutputMonth)}" +
                    "\nCombined indoor-unit electrical input: ${kwh(indoorElectricalMonth)}" +
                    "\nCOP: ${cop(thermalOutputMonth, indoorElectricalMonth)}" +
                    "\nBased on ${indoorMonthlyValues.size} indoor-unit history record(s)." +
                    "\nIndoor electrical history array lengths: ${indoorHistoryLengths.joinToString().ifBlank { "Unavailable" }}" +
                    "\nRequested calendar index: ${indoorMonthIndex}" +
                    "\nNote: thermal output is currently sourced from outdoor-unit history."
                )

                copCards.add(
                    "OUTDOOR-UNIT HEATING COP · MONTHLY (DIAGNOSTIC)" +
                    "\nThermal output: ${kwh(thermalOutputMonth)}" +
                    "\nOutdoor-unit electrical input: ${kwh(outdoorElectricalMonth)}" +
                    "\nCOP: ${cop(thermalOutputMonth, outdoorElectricalMonth)}" +
                    "\nThermal history length/index: ${outdoorThermalHistoryLength}/${outdoorThermalIndex}" +
                    "\nThermal final entries (index:value): ${outdoorThermalTail}" +
                    "\nElectrical history length/index: ${outdoorElectricalHistoryLength}/${outdoorElectricalIndex}" +
                    "\nElectrical final entries (index:value): ${outdoorElectricalTail}" +
                    "\nIndoor final entries (each unit, index:value): ${indoorElectricalTails.joinToString(" | ")}" +
                    "\nNote: month mapping is under investigation; do not treat this as a verified current-month figure."
                )
                for (i in 0 until devices.length()) {
                    val device = devices.optJSONObject(i) ?: continue
                    val mps = device.optJSONArray("managementPoints") ?: continue
                    var climate: JSONObject? = null
                    for (j in 0 until mps.length()) {
                        val mp = mps.optJSONObject(j) ?: continue
                        if (mp.optString("managementPointType") == "climateControl") { climate = mp; break }
                    }
                    val c = climate ?: continue
                    val sensory = c.optJSONObject("sensoryData")?.optJSONObject("value") ?: JSONObject()
                    val temp = c.optJSONObject("temperatureControl")?.optJSONObject("value") ?: JSONObject()
                    val mode = temp.optJSONObject("operationModes") ?: JSONObject()
                    val heat = mode.optJSONObject("heating")?.optJSONObject("setpoints")?.optJSONObject("roomTemperature")?.opt("value")
                    val cool = mode.optJSONObject("cooling")?.optJSONObject("setpoints")?.optJSONObject("roomTemperature")?.opt("value")
                    val roomTemp = firstValue(sensory, listOf("roomTemperature", "indoorTemperature", "temperature"))
                    val humidity = firstValue(sensory, listOf("humidity", "relativeHumidity"))
                    val online = device.optJSONObject("isCloudConnectionUp")?.optBoolean("value") ?: device.optBoolean("isCloudConnectionUp", false)
                    fun fieldText(obj: JSONObject, key: String): String {
                        val value = obj.opt(key) ?: return ""
                        return if (value is JSONObject) {
                            value.optString("value").takeIf { it != "null" } ?: ""
                        } else {
                            value.toString().takeIf { it != "null" } ?: ""
                        }
                    }

                    val rawName = listOf(
                        fieldText(device, "name"),
                        fieldText(device, "displayName"),
                        fieldText(device, "deviceName"),
                        fieldText(c, "name"),
                        fieldText(c, "displayName"),
                        fieldText(c, "deviceName"),
                        fieldText(device, "model")
                    ).firstOrNull { it.isNotBlank() } ?: "Daikin unit ${i + 1}"

                    val name = when {
                        rawName.contains("AP47872", ignoreCase = true) ||
                            rawName.contains("kitc", ignoreCase = true) -> "Kitchen"
                        rawName.contains("AP79424", ignoreCase = true) ||
                            rawName.contains("bed1", ignoreCase = true) -> "Bedroom"
                        rawName.contains("AP01360", ignoreCase = true) ||
                            rawName.contains("bed2", ignoreCase = true) -> "Bedroom 2"
                        else -> rawName
                    }

                    val onOff = c.optJSONObject("onOffMode")?.opt("value")?.toString()?.lowercase()
                    val rawMode = c.optJSONObject("operationMode")?.opt("value")?.toString()
                    val opMode = if (onOff == "off") {
                        "Off"
                    } else {
                        when (rawMode) {
                            "heating" -> "Heating"
                            "cooling" -> "Cooling"
                            "auto" -> "Auto"
                            "fanOnly" -> "Fan only"
                            "dry" -> "Dry"
                            "off" -> "Off"
                            else -> rawMode ?: "—"
                        }
                    }
                    cards.add("$name\n${if (online) "Online" else "Offline / unavailable"} · Mode: ${opMode.ifBlank { "—" }}\nRoom temperature: ${formatValue(roomTemp, "°C")}\nHeating setpoint: ${formatValue(heat, "°C")} · Cooling setpoint: ${formatValue(cool, "°C")}" + if (humidity != null) "\nHumidity: ${formatValue(humidity, "%")}" else "")
                }
                runOnUiThread {
                    refreshing = false; setBusy(false, "Updated ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.UK).format(java.util.Date())}")
                    showDashboardShell()
                    renderDefrostCard()
                    body.addView(label("MONTHLY HEATING PERFORMANCE"))
                    copCards.forEach { body.addView(copCard(it), marginParams()) }
                    body.addView(label("INDOOR UNITS"))
                    if (cards.isEmpty()) body.addView(label("No climate-control devices were returned. Try Refresh, or inspect the login/API response."))
                    else cards.forEach { body.addView(deviceCard(it), marginParams()) }
                }
            } catch (e: Exception) {
                runOnUiThread { refreshing = false; setBusy(false, "Could not refresh: ${friendly(e)}") }
            }
        }
    }

    private fun ensureToken(): JSONObject {
        var t = token ?: error("Not connected")
        val expiresAt = t.optLong("expires_at", 0)
        if (expiresAt > System.currentTimeMillis() / 1000 + 30) return t
        val refresh = t.optString("refresh_token")
        if (refresh.isBlank()) error("Daikin session expired. Disconnect and sign in again.")
        val clientSecret = BuildConfig.DAIKIN_CLIENT_SECRET
        if (clientSecret.isBlank()) error("Daikin client secret is not configured for this local build.")
        val basic = Base64.getEncoder().encodeToString("$CLIENT_ID:$clientSecret".toByteArray(StandardCharsets.UTF_8))
        val response = request(TOKEN_ENDPOINT, "POST", mapOf("grant_type" to "refresh_token", "refresh_token" to refresh), mapOf("Content-Type" to "application/x-www-form-urlencoded", "Authorization" to "Basic $basic"))
        val fresh = JSONObject(response.body)
        if (fresh.has("error")) error(fresh.optString("error_description", "Session refresh failed"))
        if (!fresh.has("refresh_token")) fresh.put("refresh_token", refresh)
        fresh.put("expires_at", System.currentTimeMillis() / 1000 + fresh.optLong("expires_in", 3600))
        saveToken(fresh); token = fresh
        return fresh
    }

    private data class HttpResult(val status: Int, val body: String, val headers: okhttp3.Headers) {
        fun header(name: String) = headers[name]
    }

    private fun request(url: String, method: String = "GET", fields: Map<String, String>? = null, headers: Map<String, String> = emptyMap()): HttpResult {
        val builder = Request.Builder().url(url).header("User-Agent", "DaikinLiveAndroid/0.1 (Android)")
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (method == "POST") {
            val body = if (headers["Content-Type"] == "application/x-www-form-urlencoded") {
                (fields ?: emptyMap()).toFormBody()
            } else (fields?.toString() ?: "").toRequestBody("application/json; charset=utf-8".toMediaType())
            builder.post(body)
        }
        client.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code !in listOf(200, 201, 204, 302, 303, 307, 308)) {
                val detail = try { JSONObject(body).optString("error_description", JSONObject(body).optString("errorMessage", JSONObject(body).optString("message", ""))) } catch (_: Exception) { "" }
                error("HTTP ${response.code}${if (detail.isNotBlank()) ": $detail" else ""}")
            }
            return HttpResult(response.code, body, response.headers)
        }
    }

    private fun Map<String, String>.toFormBody(): okhttp3.RequestBody {
        val form = FormBody.Builder()
        forEach { (k, v) -> form.add(k, v) }
        return form.build()
    }

    private fun saveToken(value: JSONObject) { prefs().edit().putString("token_json", value.toString()).apply() }
    private fun loadToken(): JSONObject? = try { prefs().getString("token_json", null)?.let(::JSONObject) } catch (_: Exception) { null }
    private fun clearToken() { prefs().edit().remove("token_json").apply() }
    private fun prefs() = EncryptedSharedPreferences.create(this, "daikin_secure", MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(), EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

    private fun setBusy(busy: Boolean, message: String) { status.text = message; progress.visibility = if (busy) View.VISIBLE else View.GONE }
    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(148, 163, 184))
        setPadding(0, dp(14), 0, dp(8))
        letterSpacing = 0.06f
    }

    private fun cardBackground(accent: Int = Color.rgb(51, 65, 85)) =
        GradientDrawable().apply {
            setColor(Color.rgb(30, 41, 59))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), accent)
        }

    private fun deviceCard(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(Color.rgb(226, 232, 240))
        setPadding(dp(17), dp(16), dp(17), dp(16))
        setLineSpacing(dp(4).toFloat(), 1.0f)
        background = cardBackground()
    }

    private fun copCard(text: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(16), dp(17), dp(16))
            background = cardBackground(Color.rgb(45, 212, 191))
        }

        val lines = text.split("\n")
        val heading = TextView(this).apply {
            this.text = lines.firstOrNull().orEmpty()
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.035f
            setTextColor(Color.rgb(148, 163, 184))
        }
        card.addView(heading)

        val copLine = lines.firstOrNull { it.startsWith("COP: ") }
        val copValue = copLine?.removePrefix("COP: ") ?: "Not available"
        val metric = TextView(this).apply {
            this.text = copValue
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(45, 212, 191))
            setPadding(0, dp(5), 0, dp(8))
        }
        card.addView(metric)

        lines.drop(1).filterNot { it.startsWith("COP: ") }.forEach { line ->
            card.addView(TextView(this).apply {
                this.text = line
                textSize = 13f
                setTextColor(Color.rgb(203, 213, 225))
                setPadding(0, dp(3), 0, dp(3))
            })
        }

        return card
    }
    private fun marginParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun friendly(e: Exception): String = (e.message ?: e.javaClass.simpleName).replace(Regex("https?://\\S+"), "Daikin service").take(220)
    private fun firstValue(obj: JSONObject, keys: List<String>): Any? { for (k in keys) { val v = obj.optJSONObject(k)?.opt("value") ?: obj.opt(k); if (v != null && v != JSONObject.NULL) return v }; return null }
    private fun formatValue(value: Any?, unit: String): String = if (value == null || value == JSONObject.NULL) "—" else "$value$unit"
    private fun randomUrlSafe(bytes: Int): String { val b = ByteArray(bytes); SecureRandom().nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b) }
    private fun randomHex(bytes: Int): String { val b = ByteArray(bytes); SecureRandom().nextBytes(b); return b.joinToString("") { "%02x".format(it) } }
    private fun form(map: Map<String, String>) = map.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun decode(s: String) = java.net.URLDecoder.decode(s, "UTF-8")

    companion object {
        private const val API_KEY = "3_xRB3jaQ62bVjqXU1omaEsPDVYC0Twi1zfq1zHPu_5HFT0zWkDvZJS97Yw1loJnTm"
        private const val CLIENT_ID = "FjS6T5oZHvzpZENIDybFRdtK"
        private const val REDIRECT_URI = "daikinunified://cdc/"
        private const val SCOPE = "openid onecta:onecta.application offline_access"
        private const val TOKEN_ENDPOINT = "https://idp.onecta.daikineurope.com/v1/oidc/token"
        private const val API_BASE = "https://api.onecta.daikineurope.com"
    }
}
