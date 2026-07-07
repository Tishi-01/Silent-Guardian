package com.svt.testapplication

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class EmergencyContactActivity : AppCompatActivity() {

    private lateinit var etCall: EditText
    private lateinit var container: LinearLayout
    private lateinit var btnAdd: TextView
    private lateinit var btnRemove: TextView
    private lateinit var btnSave: TextView

    private val editors = mutableListOf<EditText>() // up to 5

    private fun toast(msg: String) =
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_emergency_contact)

        etCall = findViewById(R.id.etCallContact)
        container = findViewById(R.id.containerMsgContacts)
        btnAdd = findViewById(R.id.btnAdd)
        btnRemove = findViewById(R.id.btnRemove)
        btnSave = findViewById(R.id.btnSave)



        // Load existing
        etCall.setText(Prefs.getPhone(this) ?: "")
        val list = Prefs.getSmsList(this)
        list.forEach { addEntry(it) }
        if (editors.isEmpty()) addEntry("")

        btnAdd.setOnClickListener { if (editors.size < 5) addEntry("") else toast("Max 5 numbers") }
        btnRemove.setOnClickListener { if (editors.isNotEmpty()) removeEntry() }
        btnSave.setOnClickListener { saveAndFinish() }
    }

    private fun addEntry(initial: String) {
        val et = EditText(this).apply {
            hint = "Enter SMS number"
            inputType = InputType.TYPE_CLASS_PHONE
            setBackgroundResource(R.drawable.edit_text_bg)
            setPadding(16, 16, 16, 16)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = 12
            layoutParams = lp
            setText(initial)
        }
        container.addView(et)
        editors.add(et)
    }

    private fun removeEntry() {
        val last = editors.removeLastOrNull() ?: return
        container.removeView(last as View)
    }

    private fun saveAndFinish() {
        val call = etCall.text?.toString()?.trim().orElse("")
        Prefs.setPhone(this, call)

        val smsList = editors.map { it.text?.toString()?.trim().orElse("") }
        Prefs.setSmsList(this, smsList)

        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun String?.orElse(fallback: String) = if (this.isNullOrEmpty()) fallback else this
}