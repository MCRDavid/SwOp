package uk.daviduk.swop.ui

import android.annotation.SuppressLint
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import uk.daviduk.swop.R
import uk.daviduk.swop.core.Operator
import uk.daviduk.swop.core.OperatorStore
import uk.daviduk.swop.core.Operators

/**
 * The operator list on the main screen: tick boxes, drag to reorder, a test button
 * per operator, and adding or removing custom codes. Plain framework views (no
 * RecyclerView) because the list is short and SwOp avoids AndroidX.
 *
 * Every change is saved straight away through [OperatorStore], so the tile and the
 * widget see it on their next hop.
 */
class OperatorListController(
    private val context: Context,
    private val container: LinearLayout,
    private val onTest: (Operator) -> Unit,
    private val onLog: (String) -> Unit,
) {

    private val store = OperatorStore(context)
    private val inflater = LayoutInflater.from(context)

    private var operators: List<Operator> = store.load()
    private var currentNumeric: String? = null
    private var testsEnabled = false
    private var runningNumeric: String? = null

    /** The row being dragged, if any. Rebuilding the list waits until the drag ends. */
    private var dragging: View? = null
    private var dragStartRawY = 0f
    private var rebuildAfterDrag = false

    fun reload() {
        operators = store.load()
        rebuild()
    }

    /** Marks the SIM's current network in the list. */
    fun setCurrent(numeric: String?) {
        if (numeric == currentNumeric) return
        currentNumeric = numeric
        rebuild()
    }

    /** Enables the test buttons, and shows which operator a running hop is going to. */
    fun setHopState(canTest: Boolean, runningTo: String?) {
        if (canTest == testsEnabled && runningTo == runningNumeric) return
        testsEnabled = canTest
        runningNumeric = runningTo
        rebuild()
    }

    /** The display name of a listed network, for "Hopping to O2". */
    fun nameOf(numeric: String): String? = operators.firstOrNull { it.numeric == numeric }?.name

    fun showAddDialog() {
        val view = inflater.inflate(R.layout.dialog_add_operator, null)
        val nameField = view.findViewById<EditText>(R.id.addName)
        val codeField = view.findViewById<EditText>(R.id.addCode)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.operator_add_title)
            .setView(view)
            .setPositiveButton(R.string.operator_add_confirm, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            // Replace the default click so the dialog stays open when the input is wrong.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                Operators.add(operators, codeField.text.toString(), nameField.text.toString())
                    .onSuccess { updated ->
                        commit(updated)
                        onLog("Added ${nameField.text.toString().trim()} (${codeField.text.toString().trim()})")
                        dialog.dismiss()
                    }
                    .onFailure { e ->
                        val field = if (Operators.isValidNumeric(codeField.text.toString().trim())) nameField else codeField
                        field.error = e.message
                        field.requestFocus()
                    }
            }
        }
        dialog.show()
    }

    fun confirmReset() {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.operators_reset_title)
            .setMessage(R.string.operators_reset_message)
            .setPositiveButton(R.string.operators_reset_confirm) { _, _ ->
                commit(Operators.DEFAULTS)
                onLog("Network list reset to defaults")
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // Rows

    private fun commit(updated: List<Operator>) {
        operators = updated
        store.save(updated)
        rebuild()
    }

    private fun rebuild() {
        if (dragging != null) {
            rebuildAfterDrag = true
            return
        }
        container.removeAllViews()
        operators.forEach { container.addView(row(it)) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun row(op: Operator): View {
        val row = inflater.inflate(R.layout.item_operator, container, false)
        row.tag = op.numeric

        val name = row.findViewById<TextView>(R.id.name)
        val code = row.findViewById<TextView>(R.id.code)
        val enabled = row.findViewById<CheckBox>(R.id.enabled)
        val test = row.findViewById<Button>(R.id.test)
        val remove = row.findViewById<ImageButton>(R.id.remove)
        val handle = row.findViewById<ImageView>(R.id.dragHandle)

        val isCurrent = op.numeric == currentNumeric
        name.text = op.name
        code.text = op.numeric
        // The badge is hidden from TalkBack, so the code line says it instead.
        code.contentDescription = context.getString(
            if (isCurrent) R.string.operator_code_current else R.string.operator_code,
            op.numeric,
        )
        row.findViewById<View>(R.id.currentBadge).visibility = if (isCurrent) View.VISIBLE else View.GONE

        enabled.isChecked = op.enabled
        enabled.contentDescription = op.name
        enabled.setOnCheckedChangeListener { _, checked ->
            operators = Operators.setEnabled(operators, op.numeric, checked)
            store.save(operators)
        }

        val running = runningNumeric == op.numeric
        test.setText(if (running) R.string.operator_testing else R.string.operator_test)
        test.isEnabled = testsEnabled && runningNumeric == null
        test.contentDescription = "${context.getString(R.string.operator_test)} ${op.name}"
        test.setOnClickListener { onTest(op) }

        if (op.builtIn) {
            remove.visibility = View.INVISIBLE
            remove.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            remove.contentDescription = context.getString(R.string.operator_remove, op.name)
            remove.setOnClickListener { confirmRemove(op) }
        }

        handle.contentDescription = context.getString(R.string.operator_drag, op.name)
        handle.setOnTouchListener { _, event -> onHandleTouch(row, event) }
        handle.accessibilityDelegate = MoveActions(row)
        return row
    }

    private fun confirmRemove(op: Operator) {
        MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.operator_remove_title, op.name))
            .setMessage(context.getString(R.string.operator_remove_message, op.name, op.numeric))
            .setPositiveButton(R.string.operator_remove_confirm) { _, _ ->
                commit(Operators.remove(operators, op.numeric))
                onLog("Removed ${op.name} (${op.numeric})")
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // Drag to reorder.
    //
    // The dragged row follows the finger with translationY. When it passes the middle
    // of a neighbour, the neighbour is moved to the other side of it. The dragged row
    // itself is never removed from the layout, because that would cancel the touch.

    private fun onHandleTouch(row: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (dragging != null) return false
                dragging = row
                dragStartRawY = event.rawY
                row.parent.requestDisallowInterceptTouchEvent(true)
                row.elevation = 8 * context.resources.displayMetrics.density
                row.alpha = 0.9f
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging !== row) return false
                var offset = event.rawY - dragStartRawY
                val index = container.indexOfChild(row)
                val below = container.getChildAt(index + 1)
                val above = container.getChildAt(index - 1)
                if (below != null && offset > below.height / 2f) {
                    container.removeView(below)
                    container.addView(below, index)
                    dragStartRawY += below.height
                    offset -= below.height
                } else if (above != null && offset < -above.height / 2f) {
                    container.removeView(above)
                    container.addView(above, index)
                    dragStartRawY -= above.height
                    offset += above.height
                }
                row.translationY = offset
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging !== row) return false
                row.translationY = 0f
                row.elevation = 0f
                row.alpha = 1f
                dragging = null
                saveViewOrder()
                if (rebuildAfterDrag) {
                    rebuildAfterDrag = false
                    rebuild()
                }
            }
        }
        return true
    }

    private fun saveViewOrder() {
        val order = (0 until container.childCount).map { container.getChildAt(it).tag as String }
        val reordered = order.mapNotNull { numeric -> operators.firstOrNull { it.numeric == numeric } }
        if (reordered.map { it.numeric } != operators.map { it.numeric } && reordered.size == operators.size) {
            operators = reordered
            store.save(reordered)
            onLog("New order: ${reordered.joinToString(", ") { it.name }}")
        }
    }

    private fun move(row: View, by: Int) {
        val from = container.indexOfChild(row)
        val updated = Operators.move(operators, from, from + by)
        if (updated === operators) return
        commit(updated)
        container.announceForAccessibility(updated[from + by].name)
    }

    /** "Move up" and "Move down" for TalkBack and switch access users. */
    private inner class MoveActions(private val row: View) : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            val index = container.indexOfChild(row)
            if (index > 0) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_move_up, context.getString(R.string.operator_move_up)))
            }
            if (index in 0 until container.childCount - 1) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_move_down, context.getString(R.string.operator_move_down)))
            }
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean = when (action) {
            R.id.action_move_up -> { move(row, -1); true }
            R.id.action_move_down -> { move(row, 1); true }
            else -> super.performAccessibilityAction(host, action, args)
        }
    }
}
