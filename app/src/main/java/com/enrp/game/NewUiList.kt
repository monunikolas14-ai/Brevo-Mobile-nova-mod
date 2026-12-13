package com.enrp.game

import com.enrp.game.core.Samp
import com.enrp.game.gui.endless.BankPanel
import com.enrp.game.gui.endless.EndlessIds
import com.enrp.game.gui.endless.InteractionMenu
import com.enrp.game.gui.endless.OrgMenu
import com.enrp.game.gui.endless.FamilyMenu
import com.enrp.game.gui.endless.InventoryPanel
import com.enrp.game.gui.endless.PhonePanel
import com.enrp.game.gui.endless.StorePanel
import com.enrp.game.gui.endless.PromoPanel
import com.enrp.game.gui.endless.ReportPanel
import com.enrp.game.gui.endless.SideMenu
import kotlin.reflect.KClass

/** Anything the server can open through packet 254 (old NativeGui screens and the new glass panels). */
interface UiPanel {
    fun receivePacket(actionId: Int, json: String)
    fun destroy()
    fun toggle(show: Boolean)
}

object NewUiList {
    const val ACTION_CREATE     = -1
    const val ACTION_DESTROY    = -2

    // temporarily hide without deleting
    const val ACTION_SHOW       = -3
    const val ACTION_HIDE       = -4

    const val ACTION_ONCLOSED   = -5
    const val ACTION_GOTOP      = -6

    private val list: HashMap<Int, KClass<out UiPanel>> = hashMapOf(
        EndlessIds.SIDE_MENU to SideMenu::class,
        EndlessIds.REPORT    to ReportPanel::class,
        EndlessIds.PROMO     to PromoPanel::class,
        EndlessIds.BANK      to BankPanel::class,
        EndlessIds.INTERACT  to InteractionMenu::class,
        EndlessIds.ORG       to OrgMenu::class,
        EndlessIds.FAMILY    to FamilyMenu::class,
        EndlessIds.PHONE     to PhonePanel::class,
        EndlessIds.INVENTORY to InventoryPanel::class,
        EndlessIds.STORE     to StorePanel::class,
        com.enrp.game.gui.endless.FactionMenu.UI to com.enrp.game.gui.endless.FactionMenu::class,
        com.enrp.game.gui.endless.WarehousePanel.UI to com.enrp.game.gui.endless.WarehousePanel::class,
    )

    private val instances: HashMap<Int, UiPanel> = hashMapOf()

    private fun getInstance(id: Int, create: Boolean = true): UiPanel? {
        instances[id]?.let { return it }
        if (!create) return null
        // ENDLESS: the phone's "Brevo Pay" app opens the bank channel with the Brevo Pay screen
        val clazz = (if (id == EndlessIds.BANK && com.enrp.game.gui.endless.EndlessPayPanel.pending) {
            com.enrp.game.gui.endless.EndlessPayPanel.pending = false
            com.enrp.game.gui.endless.EndlessPayPanel::class
        } else list[id]) ?: run { println("NewUiList: no class for ui $id"); return null }
        val inst = clazz.java.getDeclaredConstructor().newInstance()
        instances[id] = inst
        return inst
    }

    private fun deleteIfExists(id: Int) {
        instances.remove(id)?.destroy()
    }

    /** a panel closed itself (close button / back): forget it so the next open makes a fresh one */
    @JvmStatic
    fun forget(target: UiPanel) {
        instances.entries.removeAll { it.value === target }
    }

    @JvmStatic
    fun getUiId(targetClass: Any): Int {
        instances.entries.find { it.value === targetClass }?.let { return it.key }
        // asked from a constructor before it is stored: look it up by class
        return list.entries.find { it.value.java == targetClass.javaClass }?.key ?: -999
    }

    @JvmStatic
    fun receiveUiPacket(uiId: Int, actionId: Int, json: String = "") {
        Samp.activity.runOnUiThread {
            // ENDLESS: before, every action also fell into the last "else" -> a destroyed panel was
            // created again right away and hide/show were delivered as normal packets.
            // ENDLESS: one broken panel / bad JSON from the server must not close the whole game
            try {
                when (actionId) {
                    ACTION_CREATE  -> getInstance(uiId)
                    ACTION_DESTROY -> deleteIfExists(uiId)
                    ACTION_HIDE    -> getInstance(uiId, false)?.toggle(false)
                    ACTION_SHOW    -> getInstance(uiId, false)?.toggle(true)
                    else           -> getInstance(uiId)?.receivePacket(actionId, json)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                println("NewUiList: ui $uiId action $actionId failed: $e")
            }
        }
    }
}
