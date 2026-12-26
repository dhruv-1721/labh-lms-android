package com.labhlms.nativeapp

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val scriptUrl =
        "https://script.google.com/macros/s/AKfycby2ATypGsrQsYAA0Mw1ruUU0_pfy6hv-i0-hTqm3m63A8MPW1rxobhMnhcLdRyr0PTung/exec"

    private val executor = Executors.newSingleThreadExecutor()
    private val allItems = mutableListOf<String>()
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar

    private var salesmanMobile = ""
    private var salesmanName = "Salesman"
    private var currentLat = ""
    private var currentLng = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestLocationIfNeeded()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F4F7FB"))
            setPadding(32, 48, 32, 32)
        }

        val header = TextView(this).apply {
            text = "Labh LMS"
            textSize = 24f
            setTextColor(Color.parseColor("#0F172A"))
        }

        statusText = TextView(this).apply {
            text = "Salesman login karo..."
            setTextColor(Color.parseColor("#475569"))
            setPadding(0, 6, 0, 14)
        }

        val searchBox = EditText(this).apply {
            hint = "Search shop / owner / mobile..."
            setBackgroundColor(Color.WHITE)
            setPadding(24, 20, 24, 20)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 14, 0, 14)
        }

        val btnLogin = Button(this).apply {
            text = "Login"
            setOnClickListener { showLoginDialog() }
        }

        val btnRefresh = Button(this).apply {
            text = "Refresh"
            setOnClickListener { fetchData() }
        }

        val btnAdd = Button(this).apply {
            text = "+ Order"
            setOnClickListener { showAddDialog() }
        }

        btnRow.addView(btnLogin)
        btnRow.addView(btnRefresh)
        btnRow.addView(btnAdd)

        progressBar = ProgressBar(this)

        val listView = ListView(this).apply {
            setBackgroundColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        listView.adapter = adapter

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                val filtered = if (q.isEmpty()) allItems else allItems.filter { it.lowercase().contains(q) }
                adapter.clear()
                adapter.addAll(filtered)
                adapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        root.addView(header)
        root.addView(statusText)
        root.addView(searchBox)
        root.addView(btnRow)
        root.addView(progressBar)
        root.addView(listView)

        setContentView(root)

        val savedMob = getSharedPreferences("lms_prefs", MODE_PRIVATE).getString("mobile", "").orEmpty()
        if (savedMob.length >= 10) {
            verifySalesmanLogin(savedMob)
        } else {
            showLoginDialog()
        }
    }

    private fun requestLocationIfNeeded() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                101
            )
        } else {
            readLastLocation()
        }
    }

    private fun readLastLocation() {
        try {
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc != null) {
                currentLat = loc.latitude.toString()
                currentLng = loc.longitude.toString()
            }
        } catch (_: Exception) {}
    }

    private fun showLoginDialog() {
        val phoneInput = EditText(this).apply {
            hint = "Salesman Mobile (10 digits)"
            setText(salesmanMobile)
        }

        AlertDialog.Builder(this)
            .setTitle("Salesman Login")
            .setView(phoneInput)
            .setCancelable(false)
            .setPositiveButton("Verify & Open") { _, _ ->
                val mob = phoneInput.text.toString().replace(Regex("\\D"), "")
                verifySalesmanLogin(mob)
            }
            .show()
    }

    private fun verifySalesmanLogin(mobile: String) {
        progressBar.visibility = ProgressBar.VISIBLE
        statusText.text = "Verifying $mobile..."

        executor.execute {
            try {
                val url = "$scriptUrl?action=login&phone=${URLEncoder.encode(mobile, "UTF-8")}"
                val (code, body) = httpGet(url)
                val json = JSONObject(body)
                val ok = json.optBoolean("ok", false)

                runOnUiThread {
                    progressBar.visibility = ProgressBar.GONE
                    if (ok) {
                        salesmanMobile = json.optString("mobile", mobile)
                        salesmanName = json.optString("name", "Salesman")
                        getSharedPreferences("lms_prefs", MODE_PRIVATE)
                            .edit().putString("mobile", salesmanMobile).apply()
                        statusText.text = "$salesmanName ($salesmanMobile) - HTTP $code"
                        fetchData()
                    } else {
                        statusText.text = json.optString("error", "Login failed")
                        showLoginDialog()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    progressBar.visibility = ProgressBar.GONE
                    statusText.text = "Server connection fail: ${e.message}"
                    showLoginDialog()
                }
            }
        }
    }

    private fun fetchData() {
        progressBar.visibility = ProgressBar.VISIBLE
        statusText.text = "Syncing buyers..."
        readLastLocation()

        executor.execute {
            try {
                val url = "$scriptUrl?action=getBuyers&mobile=${URLEncoder.encode(salesmanMobile, "UTF-8")}"
                val (code, body) = httpGet(url)
                val parsed = parseRows(body)

                runOnUiThread {
                    allItems.clear()
                    allItems.addAll(parsed)
                    adapter.clear()
                    adapter.addAll(parsed)
                    adapter.notifyDataSetChanged()
                    statusText.text = "$salesmanName | Records: ${parsed.size} (HTTP $code)"
                    progressBar.visibility = ProgressBar.GONE
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Error: ${e.message}"
                    progressBar.visibility = ProgressBar.GONE
                }
            }
        }
    }

    private fun httpGet(targetUrl: String): Pair<Int, String> {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            instanceFollowRedirects = true
        }
        val code = conn.responseCode
        val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        conn.disconnect()
        return Pair(code, body)
    }

    private fun parseRows(raw: String): List<String> {
        val out = mutableListOf<String>()
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                out.add(formatRow(obj) ?: arr.optString(i))
            }
        } else if (trimmed.startsWith("{")) {
            val obj = JSONObject(trimmed)
            val dataArr = obj.optJSONArray("buyers") ?: obj.optJSONArray("data") ?: obj.optJSONArray("rows")
            if (dataArr != null) {
                for (i in 0 until dataArr.length()) {
                    val rowObj = dataArr.optJSONObject(i)
                    out.add(formatRow(rowObj) ?: dataArr.opt(i).toString())
                }
            } else {
                out.add(trimmed)
            }
        } else {
            out.add(trimmed)
        }
        return out
    }

    private fun formatRow(obj: JSONObject?): String? {
        if (obj == null) return null
        val keys = obj.keys()
        val parts = mutableListOf<String>()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)?.toString().orEmpty()
            if (v.isNotBlank()) parts.add("$k: $v")
        }
        return if (parts.isEmpty()) obj.toString() else parts.joinToString("  |  ")
    }

    private fun showAddDialog() {
        val shopInput = EditText(this).apply { hint = "Shop Name" }
        val itemInput = EditText(this).apply { hint = "Item Name" }
        val qtyInput = EditText(this).apply { hint = "Qty (e.g. 5)" }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 12)
            addView(shopInput)
            addView(itemInput)
            addView(qtyInput)
        }

        AlertDialog.Builder(this)
            .setTitle("Add Order")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val qty = qtyInput.text.toString().trim().toDoubleOrNull() ?: 1.0
                val itemsArr = JSONArray().put(
                    JSONObject().apply {
                        put("name", itemInput.text.toString().trim())
                        put("qty", qty)
                    }
                )
                val payload = JSONObject().apply {
                    put("action", "submitOrder")
                    put("salesmanMobile", salesmanMobile)
                    put("salesmanName", salesmanName)
                    put("shopName", shopInput.text.toString().trim())
                    put("lat", currentLat)
                    put("lng", currentLng)
                    put("items", itemsArr)
                }
                postData(payload)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun postData(payload: JSONObject) {
        progressBar.visibility = ProgressBar.VISIBLE
        statusText.text = "Saving..."

        executor.execute {
            try {
                val conn = (URL(scriptUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                    setRequestProperty("Content-Type", "text/plain; charset=UTF-8")
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(payload.toString())
                    it.flush()
                }

                val code = conn.responseCode
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                conn.disconnect()

                runOnUiThread {
                    Toast.makeText(this, "Saved (HTTP $code): $body", Toast.LENGTH_SHORT).show()
                    fetchData()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Save failed: ${e.message}"
                    progressBar.visibility = ProgressBar.GONE
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
