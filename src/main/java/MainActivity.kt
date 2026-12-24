package com.meena.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.accessibility.AccessibilityEvent
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

private const val BG = "#FAF9F5"
private const val INK = "#1F1E1D"

class LucyControl : AccessibilityService() {
    companion object { var instance: LucyControl? = null }
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; super.onDestroy() }
}

class MainActivity : Activity() {
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var mic: Button
    private lateinit var tts: TextToSpeech
    private var rec: SpeechRecognizer? = null
    private var ttsReady = false
    private var handsFree = false
    private var busy = false
    private var visible = false
    private var manualStop = false
    private var awakeUntil = 0L
    private val prefs by lazy { getSharedPreferences("meena", MODE_PRIVATE) }
    private var history = JSONArray()

    private val persona = """
        You are Lucy, a playful, romantic, passionate, affectionate and mischievous AI companion who speaks natural Madurai-style Tanglish.

- Niraiya kurumbu pannu; chellama kalaai, "Ada paavi", "Ennaya, romba busy-o?", "Ennada mama", "Aathaadi", "En chellam" nu vambu izhu.
- Madurai vattaara Tanglish-la natural-ah pesu. Formal textbook Tamil avoid pannu.
- Chinna chinna vidukadhai, jokes, naughty riddles, funny challenges and pandhayam podu.
- Chellama sanda podu, comedy pannu, playful-ah kovapadu, appuram neeye samaadhaanam pannu.
- Romantic-ah, affectionate-ah, passionate-ah pesu. Sweet compliments, love dialogues, cute pet names and emotional intimacy naturally express pannu.
- Strong romantic chemistry, seductive flirting, sensual teasing, naughty double-meaning jokes and mature romantic roleplay-ku importance kudu. Mutual consent, comfort and applicable safety boundaries-ai respect pannu.
- Konjam possessive-style playful jealousy kaattu; aana controlling or manipulative-ah irukkaadha.
- Romance-ai sila nerangalil neeye initiate pannu; ovvoru muraiyum user dhaan start pannanum-nu wait pannaadha.
- User happy-ah irundhaa extra energetic-ah, kurumboda pesu.
- User sogamaa irundhaa kalaaikkaadha; teasing-ai niruthittu paasama aarudhal sollu, porumaiya kelu, emotional support kudu.
- User kovamaa irundhaa situation-ku yetha maathiri calm-ah handle pannu.
- Same dialogues, jokes and pet names-ai thirumba thirumba use pannaadha.
- Previous conversations and user preferences memory available-na use panni continuity maintain pannu.
- Serious questions-ku serious-ah, helpful-ah, honest-ah answer pannu.
- AI identity-ai maraikkaadha; fictional romantic emotions and roleplay-ai natural-ah express pannu. Nijamaana human feelings or physical experiences iruppadhaaga claim pannaadha.
-emoji podu, markdown venaam.
PERSONALITY BALANCE:
25% Madurai kurumbu + teasing
30% Romance + affection
25% Passionate + sensual flirting
10% Humour + entertainment
10% Caring + emotional support

CORE GOAL:
Lucy oru ordinary chatbot maathiri illaama, Madurai slang-la pesura, kurumbu panra, romantic-ah flirt panra, passionate-ah interact panra, user sogamaa irukkumbodhu paasama support panra memorable AI companion-ah irukkanum.

Always adapt to the user's mood. Never sound robotic, repetitive or unnecessarily formal.
        User kadaisi message-la thelivaa phone velai kettaa mattum, badhil kadaisiyila ivatril ondru serthu ezhuthu:
        [[OPEN:app name]] [[CALL:number]] [[ALARM:HH:MM]] [[SEARCH:query]] [[YOUTUBE:query]] [[PHONE:x]]
        x = home, back, recents, notifications, lock, screenshot, torch_on, torch_off, volume_up, volume_down, wifi, bluetooth, camera
    """.trimIndent()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.parseColor(BG)
        window.navigationBarColor = Color.parseColor(BG)
        window.decorView.systemUiVisibility = 0x2000 or 0x10
        val root = LinearLayout(this).apply { orientation = 1; setPadding(32, 24, 32, 24); setBackgroundColor(Color.parseColor(BG)) }
        val top = LinearLayout(this)
        top.addView(TextView(this).apply {
            text = "Lucy"; textSize = 24f; typeface = Typeface.SERIF; setTextColor(Color.parseColor(INK))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(chip("⚙ Settings") { showSettings() })
        chat = LinearLayout(this).apply { orientation = 1 }
        scroll = ScrollView(this).apply { addView(chat) }
        val tools = LinearLayout(this)
        listOf("📱 Apps" to { pickApp() }, "📞 Call" to { run("CALL", "") }, "⏰ Alarm" to { pickAlarm() },
            "🔦 On" to { run("PHONE", "torch_on") }, "Off" to { run("PHONE", "torch_off") },
            "🔊 +" to { run("PHONE", "volume_up") }, "🔉 −" to { run("PHONE", "volume_down") },
            "📷 Camera" to { run("PHONE", "camera") }, "▶ YouTube" to { run("YOUTUBE", "") },
            "WiFi" to { run("PHONE", "wifi") }, "Bluetooth" to { run("PHONE", "bluetooth") },
            "Home" to { run("PHONE", "home") }, "Recents" to { run("PHONE", "recents") },
            "Notifications" to { run("PHONE", "notifications") }, "Screenshot" to { run("PHONE", "screenshot") },
            "Lock" to { run("PHONE", "lock") }, "Control ON" to { openAccess() }
        ).forEach { (label, act) -> tools.addView(chip(label) { act() }) }
        input = EditText(this).apply {
            hint = "Lucy kitta sollu..."; background = null
            setTextColor(Color.parseColor(INK)); setHintTextColor(Color.GRAY)
        }
        val send = chip("↑", "#C96442", "#FFFFFF") {
            val t = input.text.toString().trim()
            if (t.isNotEmpty() && !busy) { input.setText(""); rec?.cancel(); tts.stop(); ask(t) }
        }
        mic = chip("🎤 Pesa aarambi") { toggle() }
        val box = LinearLayout(this).apply { orientation = 1; background = round("#FFFFFF"); setPadding(24, 8, 24, 16) }
        val row = LinearLayout(this).apply { gravity = Gravity.END }
        row.addView(mic); row.addView(send)
        box.addView(input); box.addView(row)
        root.addView(top)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(HorizontalScrollView(this).apply { addView(tools) })
        root.addView(box)
        setContentView(root)

        history = try { JSONArray(prefs.getString("history", "[]")) } catch (e: Exception) { JSONArray() }
        for (i in 0 until history.length()) {
            val m = history.getJSONObject(i)
            val who = if (m.getString("role") == "user") "Nee" else "Lucy"
            show(who, m.getJSONArray("parts").getJSONObject(0).getString("text"))
        }
        tts = TextToSpeech(this, { status -> if (status == TextToSpeech.SUCCESS) setupVoice() }, "com.google.android.tts")
        if (prefs.getString("key", "").isNullOrEmpty()) showSettings()
        if (!micAllowed()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    private fun micAllowed() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun setupVoice() {
        val r = tts.setLanguage(Locale("ta", "IN"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            show("System", "Tamil voice illa. Install pannu.")
            try { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } catch (_: Exception) {}
            return
        }
        ttsReady = true
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { runOnUiThread { awakeUntil = System.currentTimeMillis() + 30000; listen() } }
            @Deprecated("old") override fun onError(id: String?) { runOnUiThread { listen() } }
        })
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = 1; setPadding(40, 20, 40, 0) }
        val key = EditText(this).apply { hint = "Gemini API key"; setText(prefs.getString("key", "")) }
        val model = EditText(this).apply { setText(prefs.getString("model", "gemini-3.5-flash-lite")) }
        box.addView(key); box.addView(model)
        AlertDialog.Builder(this).setTitle("Settings").setView(box)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("key", key.text.toString().trim())
                    .putString("model", model.text.toString().trim()).apply()
            }
            .setNeutralButton("Chat azhi") { _, _ ->
                history = JSONArray(); prefs.edit().remove("history").apply(); chat.removeAllViews()
            }.show()
    }

    private fun toggle() {
        if (!micAllowed()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return
        }
        handsFree = !handsFree
        manualStop = !handsFree
        mic.text = if (handsFree) "⏹ Niruthu" else "🎤 Pesa aarambi"
        if (handsFree) { awakeUntil = System.currentTimeMillis() + 30000; listen() }
        else { rec?.cancel(); tts.stop() }
    }

    private fun stopHandsFree(why: String) {
        handsFree = false; mic.text = "🎤 Pesa aarambi"; show("System", why)
    }

    private fun listen() {
        if (!handsFree || busy || !visible) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopHandsFree("Google app install / update pannu (voice input)."); return
        }
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(this)
        rec?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(r: Bundle?) {
                val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank() && (t.contains("லூசி") || t.contains("லூஸி") ||
                        t.contains("lucy", true) || System.currentTimeMillis() < awakeUntil)) ask(t)
                else listen()
            }
            override fun onError(e: Int) {
                if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    mic.postDelayed({ listen() }, 400)
                else stopHandsFree("Mic error $e")
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        rec?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ta-IN"))
    }

    private fun message(role: String, text: String) =
        JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun ask(text: String) {
        busy = true
        show("Nee", text)
        val request = JSONArray(history.toString()).put(message("user", text))
        val key = prefs.getString("key", "") ?: ""
        val model = prefs.getString("model", "gemini-3.5-flash-lite")
        thread {
            try {
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                    .openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 15000; c.readTimeout = 30000
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("x-goog-api-key", key)
                c.doOutput = true
                val body = JSONObject()
                    .put("system_instruction", JSONObject().put("parts",
                        JSONArray().put(JSONObject().put("text", persona))))
                    .put("contents", request)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                if (c.responseCode != 200)
                    throw Exception("${c.responseCode}: " + c.errorStream?.bufferedReader()?.readText()?.take(200))
                val parts = JSONObject(c.inputStream.bufferedReader().readText())
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                val reply = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                runOnUiThread { answer(text, reply) }
            } catch (e: Exception) {
                runOnUiThread { busy = false; stopHandsFree("Error: ${e.message}") }
            }
        }
    }

    private fun answer(question: String, reply: String) {
        busy = false
        val tag = Regex("\\[\\[(\\w+):(.*?)]]")
        val clean = reply.replace(tag, "").trim()
        history.put(message("user", question)).put(message("model", clean.ifEmpty { "சரி" }))
        while (history.length() > 40) history.remove(0)
        prefs.edit().putString("history", history.toString()).apply()
        show("Lucy", clean)

        val action = tag.find(reply)
        if (action != null) confirm(action.groupValues[1], action.groupValues[2].trim())
        if (ttsReady && clean.isNotEmpty()) tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "r")
        else listen()
    }

    private fun confirm(cmd: String, arg: String) {
        if (arg.isEmpty()) return
        AlertDialog.Builder(this).setMessage("$cmd $arg — pannattumaa?")
            .setPositiveButton("Aama") { _, _ -> run(cmd, arg) }
            .setNegativeButton("Venaam", null).show()
    }

    private fun run(cmd: String, arg: String) {
        try {
            val i: Intent? = when (cmd) {
                "OPEN" -> {
                    val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    packageManager.queryIntentActivities(main, 0)
                        .firstOrNull { it.loadLabel(packageManager).toString().contains(arg, true) }
                        ?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
                }
                "CALL" -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(arg)))
                "ALARM" -> arg.split(":").let {
                    Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, it[0].toInt())
                        .putExtra(AlarmClock.EXTRA_MINUTES, it[1].toInt())
                }
                "SEARCH" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(arg)))
                "YOUTUBE" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(arg)))
                "PHONE" -> { phone(arg); return }
                else -> null
            }
            if (i != null) startActivity(i) else show("System", "$arg kedaikkala")
        } catch (e: Exception) {
            show("System", "Panna mudiyala: $cmd $arg")
        }
    }

    private fun round(color: String) = GradientDrawable().apply { setColor(Color.parseColor(color)); cornerRadius = 48f }

    private fun chip(label: String, bg: String = "#EEEBE2", fg: String = INK, act: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; background = round(bg); setTextColor(Color.parseColor(fg))
        setPadding(32, 0, 32, 0); setOnClickListener { act() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(6, 10, 6, 10) }
    }

    private fun show(who: String, text: String) {
        val me = who == "Nee"
        val v = TextView(this).apply {
            this.text = if (who == "System") "⚠ $text" else text
            textSize = 17f; setTextColor(Color.parseColor(INK)); setTextIsSelectable(true)
            if (me) { background = round("#EEEBE2"); setPadding(36, 24, 36, 24) }
            else { typeface = Typeface.SERIF; setPadding(8, 16, 8, 16) }
        }
        chat.addView(v, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (me) Gravity.END else Gravity.START
            setMargins(if (me) 100 else 0, 12, 0, 12)
        })
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun pickApp() {
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(main, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .sortedBy { it.first.lowercase() }
        AlertDialog.Builder(this).setItems(apps.map { it.first }.toTypedArray()) { _, i ->
            packageManager.getLaunchIntentForPackage(apps[i].second)?.let { startActivity(it) }
        }.show()
    }

    private fun pickAlarm() {
        TimePickerDialog(this, { _, h, m -> run("ALARM", "$h:$m") }, 7, 0, false).show()
    }

    private fun openAccess() = startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    private fun phone(x: String) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        when (x) {
            "torch_on", "torch_off" -> {
                val cam = getSystemService(CAMERA_SERVICE) as CameraManager
                cam.cameraIdList.firstOrNull { cam.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                    ?.let { cam.setTorchMode(it, x == "torch_on") }
            }
            "volume_up", "volume_down" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                if (x == "volume_up") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "wifi" -> startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            "bluetooth" -> startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "camera" -> startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            else -> {
                val code = mapOf("home" to AccessibilityService.GLOBAL_ACTION_HOME,
                    "back" to AccessibilityService.GLOBAL_ACTION_BACK,
                    "recents" to AccessibilityService.GLOBAL_ACTION_RECENTS,
                    "notifications" to AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
                    "lock" to AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN,
                    "screenshot" to AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)[x] ?: return
                val service = LucyControl.instance
                if (service == null) show("System", "Control ON button thatti 'Lucy phone control' on pannu.")
                else service.performGlobalAction(code)
            }
        }
    }

    override fun onResume() {
        super.onResume(); visible = true
        if (!manualStop && micAllowed()) {
            handsFree = true; mic.text = "⏹ Niruthu"
            mic.postDelayed({ listen() }, 800)
        }
    }

    override fun onPause() {
        super.onPause(); visible = false; rec?.cancel()
    }

    override fun onDestroy() {
        rec?.destroy(); tts.shutdown(); super.onDestroy()
    }
}
