package ru.ebond.voicenotify

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class ContactItem(
    val key: String,
    val displayName: String,
    var isChecked: Boolean
)

class ContactsAdapter(
    private val context: Context,
    items: List<ContactItem>,
    private val onCheckedChange: (ContactItem, Boolean) -> Unit,
    private val onPlayClick: (ContactItem, String) -> Unit,
    private val onEditClick: (ContactItem) -> Unit
) : RecyclerView.Adapter<ContactsAdapter.ViewHolder>() {

    private var filteredList: List<ContactItem> = items.toList()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvContactName)
        val tvSpoken: TextView = view.findViewById(R.id.tvContactSpoken)
        val btnPlay: ImageButton = view.findViewById(R.id.btnPlayContact)
        val btnEdit: ImageButton = view.findViewById(R.id.btnEditContact)
        val cbSelected: CheckBox = view.findViewById(R.id.cbContactSelected)
    }

    fun updateList(newList: List<ContactItem>) {
        filteredList = newList.toList()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_contact, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = filteredList[position]
        val prefs = context.getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val customText = prefs.getString("custom_contact_${item.key}", null)?.trim()
        val spokenText = if (!customText.isNullOrEmpty()) customText else item.displayName

        holder.tvName.text = item.displayName
        if (!customText.isNullOrEmpty()) {
            holder.tvSpoken.visibility = View.VISIBLE
            holder.tvSpoken.text = "Озвучит: «$spokenText»"
        } else {
            holder.tvSpoken.visibility = View.GONE
        }

        holder.cbSelected.setOnCheckedChangeListener(null)
        holder.cbSelected.isChecked = item.isChecked
        holder.cbSelected.setOnCheckedChangeListener { _, isChecked ->
            item.isChecked = isChecked
            onCheckedChange(item, isChecked)
        }

        holder.itemView.setOnClickListener {
            holder.cbSelected.isChecked = !holder.cbSelected.isChecked
        }
        holder.btnPlay.setOnClickListener { onPlayClick(item, spokenText) }
        holder.btnEdit.setOnClickListener { onEditClick(item) }
    }

    override fun getItemCount() = filteredList.size
}