package com.labhlms.nativeapp

import android.graphics.Color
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val scriptUrl =
        "https://script.google.com/macros/s/AKfycby2ATypGsrQsYAA0Mw1ruUU0_pfy6hv-i0-hTqm3m63A8MPW1rxobhMnhcLdRyR0PTung/exec"

    private val executor = Executors.newSingleThreadExecutor()
    private val allItems = mutableListOf<String>()
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
            text = "Loading..."
            setTextColor(Color.parseColor("#475569"))
            setPadding(0, 6, 0, 14)
        }

        val searchBox = EditText(this).apply {
            hint = "Search..."
            setBackgroundColor(Color.WHITE)
            setPadding(24, 20, 24, 20)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 14, 0, 14)
        }

        val btnRefresh = Button(this).apply {
            text = "Refresh"
            setOnClickListener { fetchData() }
        }

        val btnAdd = Button(this).apply {
            text = "+ Add"
            setOnClickListener { showAddDialog() }
        }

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
        fetchData()
    }

    private fun fetchData() {
        progressBar.visibility = ProgressBar.VISIBLE
        statusText.text = "Syncing with Apps Script..."

        executor.execute {
            try {
                val conn = (URL(scriptUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                }

                val code = conn.responseCode
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                conn.disconnect()

                val parsed = parseRows(body)
                runOnUiThread {
                    allItems.clear()
                    allItems.addAll(parsed)
                    adapter.clear()
                    adapter.addAll(parsed)
                    adapter.notifyDataSetChanged()
                    statusText.text = "Records: ${parsed.size} (HTTP $code)"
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
            val dataArr = obj.optJSONArray("data") ?: obj.optJSONArray("rows")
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
        val nameInput = EditText(this).apply { hint = "Name / Title" }
        val detailInput = EditText(this).apply { hint = "Course / Phone / Fees" }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 12)
            addView(nameInput)
            addView(detailInput)
        }

        AlertDialog.Builder(this)
            .setTitle("Add Entry")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val payload = JSONObject().apply {
                    put("name", nameInput.text.toString().trim())
                    put("detail", detailInput.text.toString().trim())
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
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(payload.toString())
                    it.flush()
                }

                val code = conn.responseCode
                conn.disconnect()

                runOnUiThread {
                    Toast.makeText(this, "Saved (HTTP $code)", Toast.LENGTH_SHORT).show()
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
