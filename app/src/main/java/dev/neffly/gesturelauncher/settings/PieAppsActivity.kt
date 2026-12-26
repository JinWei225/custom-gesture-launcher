package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import android.os.Process
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.GestureMapping
import dev.neffly.gesturelauncher.data.GestureStore
import dev.neffly.gesturelauncher.data.PieStore
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.drawer.AppInfo
import dev.neffly.gesturelauncher.drawer.AppListAdapter
import dev.neffly.gesturelauncher.drawer.AppRepository
import dev.neffly.gesturelauncher.drawer.IconCache
import dev.neffly.gesturelauncher.search.SearchScoring
import dev.neffly.gesturelauncher.ui.BaseActivity
import dev.neffly.gesturelauncher.ui.FontEngine
import dev.neffly.gesturelauncher.ui.PieMenuView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Chooses and orders the apps on the home screen's pie (see [PieStore]): + adds one from a
 * searchable list, a long-press drags a row to reorder, and the row's button removes it. An app
 * that isn't installed keeps its row, flagged, so its place is kept or given up on purpose.
 */
class PieAppsActivity : BaseActivity() {

    private val entries = ArrayList<PieStore.Entry>()
    private val adapter = PieAdapter()
    private lateinit var emptyView: View
    private lateinit var addButton: FloatingActionButton
    private var installed: List<AppInfo> = emptyList()
    private var gestures: List<GestureMapping> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pie_apps)
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }
        emptyView = findViewById(R.id.emptyView)
        addButton = findViewById(R.id.addButton)
        addButton.setOnClickListener { pickApp() }
        // Until load() has the installed apps there would be nothing to pick from.
        addButton.isEnabled = false

        findViewById<Slider>(R.id.iconSizeSlider).apply {
            valueFrom = PieMenuView.MIN_ICON_DP.toFloat()
            valueTo = PieMenuView.MAX_ICON_DP.toFloat()
            stepSize = PieMenuView.ICON_STEP_DP.toFloat()
            value = Prefs.pieIconDp(this@PieAppsActivity).toFloat()
            addOnChangeListener { _, size, fromUser ->
                if (fromUser) Prefs.setPieIconDp(this@PieAppsActivity, size.toInt())
            }
        }

        val list = findViewById<RecyclerView>(R.id.pieList)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
                val a = from.bindingAdapterPosition
                val b = to.bindingAdapterPosition
                // A row mid-removal has no position any more.
                if (a == RecyclerView.NO_POSITION || b == RecyclerView.NO_POSITION) return false
                entries.add(b, entries.removeAt(a))
                adapter.notifyItemMoved(a, b)
                return true
            }

            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) {}

            // Saved once the row is dropped, not on every step it passes.
            override fun clearView(rv: RecyclerView, holder: RecyclerView.ViewHolder) {
                super.clearView(rv, holder)
                save()
            }
        }).attachToRecyclerView(list)

        load()
    }

    private fun load() {
        lifecycleScope.launch {
            installed = withContext(Dispatchers.IO) { AppRepository.load(this@PieAppsActivity) }
                .filter { it.user == Process.myUserHandle() }
            gestures = GestureStore.all(this@PieAppsActivity)
            entries.clear()
            entries += PieStore.entries(PieStore.all(this@PieAppsActivity), installed)
            adapter.notifyDataSetChanged()
            updateChrome()
        }
    }

    private fun save() {
        PieStore.replaceAll(this, entries.map { it.component })
        updateChrome()
    }

    private fun updateChrome() {
        emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        addButton.isEnabled = entries.size < PieStore.MAX_APPS
    }

    /** A searchable list of the apps not on the pie yet; tapping one adds it to the end. */
    private fun pickApp() {
        if (entries.size >= PieStore.MAX_APPS) {
            Toast.makeText(this, getString(R.string.pie_full, PieStore.MAX_APPS), Toast.LENGTH_SHORT).show()
            return
        }
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.sheet_app_picker, null)
        FontEngine.applyTo(view)
        val search = view.findViewById<TextInputEditText>(R.id.searchInput)
        val list = view.findViewById<RecyclerView>(R.id.appList)
        val onPie = entries.mapNotNull { it.app?.key }.toSet()
        val candidates = installed.filter { it.key !in onPie }
        val pickerAdapter = AppListAdapter(scope = lifecycleScope, onClick = { app ->
            entries += PieStore.Entry(app.componentName.flattenToString(), app)
            adapter.notifyItemInserted(entries.size - 1)
            save()
            sheet.dismiss()
        })
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = pickerAdapter
        pickerAdapter.submit(candidates)
        search.doOnTextChanged { text, _, _, _ ->
            pickerAdapter.submit(SearchScoring.rankApps(candidates, text?.toString().orEmpty()))
        }
        sheet.setContentView(view)
        // The sheet wraps its content by default, and it is anchored to the bottom: a query down
        // to one or two apps shrinks it and drags the search box down the screen with it. Full
        // height keeps the box where it is; the list fills in or empties out below it.
        sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.updateLayoutParams { height = ViewGroup.LayoutParams.MATCH_PARENT }
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.show()
    }

    private inner class PieAdapter : RecyclerView.Adapter<PieAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.appIcon)
            val label: TextView = view.findViewById(R.id.appLabel)
            val warning: View = view.findViewById(R.id.warningIcon)
            val remove: View = view.findViewById(R.id.removeButton)
        }

        override fun getItemCount() = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pie_app, parent, false)
            FontEngine.applyTo(view)
            return VH(view)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val entry = entries[position]
            val app = entry.app
            holder.label.text = app?.label ?: PieStore.nameOfMissing(entry.component, gestures)
            holder.warning.isVisible = app == null
            holder.icon.setImageDrawable(if (app == null) packageManager.defaultActivityIcon else IconCache.cached(app))
            if (app != null && IconCache.cached(app) == null) {
                lifecycleScope.launch {
                    val icon = withContext(Dispatchers.IO) { IconCache.load(this@PieAppsActivity, app) }
                    if (entries.getOrNull(holder.bindingAdapterPosition)?.app?.key == app.key) {
                        holder.icon.setImageDrawable(icon)
                    }
                }
            }
            holder.remove.setOnClickListener {
                val index = holder.bindingAdapterPosition
                if (index !in entries.indices) return@setOnClickListener
                entries.removeAt(index)
                notifyItemRemoved(index)
                save()
            }
        }
    }
}
