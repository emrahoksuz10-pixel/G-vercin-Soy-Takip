package com.guvercinsoytakip.app

import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val CREATE_BACKUP = 4101
    private val OPEN_BACKUP = 4102
    private val PICK_PHOTO = 4103

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.allowContentAccess = true
        web.webViewClient = WebViewClient()
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                return try {
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                    }
                    startActivityForResult(intent, PICK_PHOTO)
                    true
                } catch (e: Exception) {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = null
                    Toast.makeText(this@MainActivity, "Fotoğraf seçici açılamadı.", Toast.LENGTH_LONG).show()
                    false
                }
            }
        }
        web.addJavascriptInterface(Bridge(), "Android")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    private var backupTransferBuffer = StringBuilder()
    private var expectedBackupChunks = 0
    private var receivedBackupChunks = 0

    inner class Bridge {
        @JavascriptInterface
        fun beginBackupTransfer(totalChunks: Int): Boolean {
            if (totalChunks <= 0 || totalChunks > 100000) return false
            synchronized(this@MainActivity) {
                backupTransferBuffer = StringBuilder()
                expectedBackupChunks = totalChunks
                receivedBackupChunks = 0
            }
            return true
        }

        @JavascriptInterface
        fun appendBackupChunk(index: Int, chunk: String): Boolean {
            synchronized(this@MainActivity) {
                if (index != receivedBackupChunks || receivedBackupChunks >= expectedBackupChunks) return false
                backupTransferBuffer.append(chunk)
                receivedBackupChunks++
                return true
            }
        }

        @JavascriptInterface
        fun finishBackupTransfer(): Boolean {
            val content = synchronized(this@MainActivity) {
                if (expectedBackupChunks == 0 || receivedBackupChunks != expectedBackupChunks) return false
                backupTransferBuffer.toString().also {
                    backupTransferBuffer = StringBuilder()
                    expectedBackupChunks = 0
                    receivedBackupChunks = 0
                }
            }
            runOnUiThread {
                try {
                    pendingBackup = content
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, "GuvercinSoyTakip_Yedek.json")
                    }
                    startActivityForResult(intent, CREATE_BACKUP)
                } catch (e: Exception) {
                    pendingBackup = null
                    Toast.makeText(this@MainActivity, "Yedek oluşturma başlatılamadı: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            return true
        }
        @JavascriptInterface
        fun saveBackup(content: String) {
            runOnUiThread {
                try {
                    pendingBackup = content
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, "GuvercinSoyTakip_Yedek.json")
                    }
                    startActivityForResult(intent, CREATE_BACKUP)
                } catch (e: Exception) {
                    pendingBackup = null
                    Toast.makeText(this@MainActivity, "Yedek oluşturma başlatılamadı: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        @JavascriptInterface
        fun importBackup() {
            runOnUiThread {
                try {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivityForResult(intent, OPEN_BACKUP)
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Yedek dosyası seçilemedi: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        @JavascriptInterface
        fun onRestoreResult(success: Boolean) {
            runOnUiThread {
                val message = if (success) "Yedek başarıyla geri yüklendi." else "Yedek geri yüklenemedi. Uygulama içindeki hata mesajını kontrol et."
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private var pendingBackup: String? = null

    @Deprecated("Deprecated in Android API; kept for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_PHOTO) {
            val result = if (resultCode == Activity.RESULT_OK && data?.data != null) {
                arrayOf(data.data!!)
            } else null
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
            return
        }
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        val uri: Uri = data.data!!
        try {
            if (requestCode == CREATE_BACKUP) {
                val content = pendingBackup ?: throw IllegalStateException("Yedek içeriği bulunamadı.")
                val output = contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Seçilen konuma yazma izni alınamadı.")
                output.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                pendingBackup = null
                Toast.makeText(this, "Yedek dosyası başarıyla kaydedildi.", Toast.LENGTH_LONG).show()
            } else if (requestCode == OPEN_BACKUP) {
                val json = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalStateException("Yedek dosyası okunamadı.")
                JSONObject(json)
                val safe = JSONObject.quote(json)
                web.evaluateJavascript(
                    "window.restoreFromNative($safe).then(function(ok){Android.onRestoreResult(!!ok);}).catch(function(){Android.onRestoreResult(false);});",
                    null
                )
            }
        } catch (e: Exception) {
            if (requestCode == CREATE_BACKUP) pendingBackup = null
            Toast.makeText(this, "Dosya işlemi başarısız: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
