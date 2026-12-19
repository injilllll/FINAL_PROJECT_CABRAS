package com.hcdc.cabras_final

import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class MainActivity : AppCompatActivity() {
    private lateinit var titleInput: EditText
    private lateinit var noteInput: EditText
    private lateinit var save: Button
    private lateinit var load: Button
    private lateinit var cancel: Button
    private lateinit var edit: Button
    private lateinit var delete: Button
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var details: View
    private lateinit var detailText: TextView
    private lateinit var ref: DatabaseReference
    private lateinit var adapter: ArrayAdapter<String>
    private val rows = arrayListOf<String>()
    private val notes = linkedMapOf<String, Entry>()
    private var selectedKey: String? = null
    private var editingKey: String? = null
    private var busy = false
    private var notesListener: ValueEventListener? = null
    private var screenStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        titleInput = findViewById(R.id.etField1)
        noteInput = findViewById(R.id.etField2)
        save = findViewById(R.id.btnSave)
        load = findViewById(R.id.btnLoad)
        cancel = findViewById(R.id.btnCancelEdit)
        edit = findViewById(R.id.btnEdit)
        delete = findViewById(R.id.btnDelete)
        list = findViewById(R.id.listViewEntries)
        empty = findViewById(R.id.tvEmpty)
        details = findViewById(R.id.noteDetails)
        detailText = findViewById(R.id.tvNoteDetails)
        ref = FirebaseDatabase.getInstance(
            "https://ipt-cabras-final-default-rtdb.asia-southeast1.firebasedatabase.app/"
        ).getReference("entries")
        adapter = ArrayAdapter(this, R.layout.note_list_row, rows)
        list.adapter = adapter
        list.choiceMode = ListView.CHOICE_MODE_SINGLE
        load.visibility = View.GONE
        list.setOnItemClickListener { _, _, position, _ ->
            val tappedKey = notes.keys.elementAt(position)
            if (selectedKey == tappedKey) {
                showList()
            } else {
                selectedKey = tappedKey
                list.setItemChecked(position, true)
                load.visibility = View.VISIBLE
            }
        }
        findViewById<Button>(R.id.btnBackToList).setOnClickListener { showList() }
        save.setOnClickListener { saveNote() }
        load.setOnClickListener { showDetails() }
        cancel.setOnClickListener { finishEditing() }
        edit.setOnClickListener {
            val note = notes[selectedKey] ?: return@setOnClickListener
            editingKey = selectedKey
            titleInput.setText(note.field1)
            noteInput.setText(note.field2)
            save.text = "Update"
            cancel.visibility = View.VISIBLE
            titleInput.requestFocus()
        }
        delete.setOnClickListener {
            val key = selectedKey ?: return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("Delete note?")
                .setMessage("This permanently deletes the selected note.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete") { _, _ ->
                    authenticated {
                        setBusy(true)
                        ref.child(key).removeValue()
                            .addOnSuccessListener {
                                if (editingKey == key) finishEditing()
                                notes.remove(key)
                                refreshRows()
                                showList()
                                setBusy(false)
                                message("Note deleted")
                            }
                            .addOnFailureListener { fail("Delete failed", it) }
                    }
                }.show()
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        listOf(save, load, cancel, edit, delete).forEach { it.isEnabled = !value }
        titleInput.isEnabled = !value
        noteInput.isEnabled = !value
        list.isEnabled = !value
    }

    private fun authenticated(action: () -> Unit) {
        if (busy) return
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) { action(); return }
        setBusy(true)
        auth.signInAnonymously()
            .addOnSuccessListener { setBusy(false); action() }
            .addOnFailureListener { fail("Sign-in failed", it) }
    }

    private fun saveNote() {
        val title = titleInput.text.toString().trim()
        val body = noteInput.text.toString().trim()
        if (title.isEmpty() || body.isEmpty()) {
            if (title.isEmpty()) titleInput.error = "Enter a title"
            if (body.isEmpty()) noteInput.error = "Enter a note"
            message("Please fill in both fields")
            return
        }
        authenticated {
            val updating = editingKey != null
            val key = editingKey ?: ref.push().key
            if (key == null) { message("Could not create note"); return@authenticated }
            val note = Entry(title, body)
            setBusy(true)
            ref.child(key).setValue(note)
                .addOnSuccessListener {
                    notes[key] = note
                    refreshRows()
                    finishEditing()
                    showList()
                    setBusy(false)
                    message(if (updating) "Note updated" else "Saved successfully")
                }
                .addOnFailureListener { fail("Save failed", it) }
        }
    }

    override fun onStart() {
        super.onStart()
        screenStarted = true
        authenticated { startLiveSync() }
    }

    override fun onStop() {
        screenStarted = false
        notesListener?.let { ref.removeEventListener(it) }
        notesListener = null
        super.onStop()
    }

    private fun startLiveSync() {
        if (!screenStarted) return
        if (notesListener != null) return
        empty.text = "Syncing notes..."
        notesListener = object : ValueEventListener {
          override fun onDataChange(snapshot: DataSnapshot) {
            try {
                val wasViewing = details.visibility == View.VISIBLE
                val loaded = linkedMapOf<String, Entry>()
                for (child in snapshot.children) {
                    val key = child.key ?: continue
                    val note = child.getValue(Entry::class.java) ?: continue
                    loaded[key] = note
                }
                notes.clear()
                notes.putAll(loaded)
                refreshRows()
                empty.text = "No records found"
                if (selectedKey != null && notes.containsKey(selectedKey)) {
                    if (wasViewing) showDetails() else {
                        list.setItemChecked(notes.keys.indexOf(selectedKey), true)
                        load.visibility = View.VISIBLE
                    }
                } else {
                    if (editingKey != null && !notes.containsKey(editingKey)) finishEditing()
                    showList()
                }
            } catch (error: DatabaseException) {
                fail("Could not read notes", error)
            }
          }
          override fun onCancelled(error: DatabaseError) {
            notesListener = null
            empty.text = "Sync failed. Reopen the app to retry."
            showList()
            message("Sync failed: ${error.message}")
          }
        }
        ref.addValueEventListener(notesListener!!)
    }

    private fun refreshRows() {
        rows.clear()
        rows.addAll(notes.values.map { "${it.field1}\n${it.field2.replace('\n', ' ').take(100)}" })
        adapter.notifyDataSetChanged()
    }

    private fun showList() {
        selectedKey = null
        list.clearChoices()
        adapter.notifyDataSetChanged()
        load.visibility = View.GONE
        details.visibility = View.GONE
        list.visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (notes.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showDetails() {
        val note = notes[selectedKey] ?: return
        list.visibility = View.GONE
        empty.visibility = View.GONE
        details.visibility = View.VISIBLE
        load.visibility = View.GONE
        detailText.text = "${note.field1}\n\n${note.field2}"
    }

    private fun finishEditing() {
        editingKey = null
        titleInput.text.clear()
        noteInput.text.clear()
        save.text = "submit"
        cancel.visibility = View.GONE
    }

    private fun fail(prefix: String, error: Exception) {
        setBusy(false)
        message("$prefix: ${error.message}")
    }

    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
