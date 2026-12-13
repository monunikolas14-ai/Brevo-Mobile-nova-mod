package com.enrp.launcher.activities

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.os.Bundle
import android.text.SpannableString
import android.text.style.UnderlineSpan
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.enrp.game.R
import com.enrp.game.databinding.EndlessSpawnActivityBinding
import com.enrp.launcher.common.BaseActivity
import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.EndlessDialogs
import com.enrp.launcher.endless.EndlessDocs
import com.enrp.launcher.endless.LiveBackground
import com.enrp.launcher.endless.Session
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/**
 * SPAWN POINT selection, shown after the character is picked and before the game loads.
 * Tapping an unlocked card saves the choice (Session.spawnChoice) and starts LoadGameActivity;
 * LoadGameActivity sends it to the database together with the auto-login window, and the
 * gamemode spawns the player there right after joining (no in-game menu any more).
 */
class SpawnActivity : BaseActivity<EndlessSpawnActivityBinding>(
    bindingInflater = { EndlessSpawnActivityBinding.inflate(it) },
    enableBackNavigation = true
) {
    private class Card(val id: Int, val label: String, val image: Int)

    // same order as the reference screen
    private val cards = listOf(
        Card(EndlessApi.SPAWN_EXIT,      "Exit\npoint",       R.drawable.endless_spawn_card_exit),
        Card(EndlessApi.SPAWN_STATION,   "Railway\nstation",  R.drawable.endless_spawn_card_station),
        Card(EndlessApi.SPAWN_APARTMENT, "Apartment",         R.drawable.endless_spawn_card_apartment),
        Card(EndlessApi.SPAWN_HOUSE,     "House",             R.drawable.endless_spawn_card_house),
        Card(EndlessApi.SPAWN_FAMILY,    "Family",            R.drawable.endless_spawn_card_family),
        Card(EndlessApi.SPAWN_FACTION,   "Faction",           R.drawable.endless_spawn_card_faction),
    )

    private lateinit var session: Session
    private var available = BooleanArray(7).also { it[EndlessApi.SPAWN_STATION] = true }
    private var loaded = false
    private var starting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = Session(this)
        LiveBackground.attach(binding.bgContainer, palette = 1)

        binding.spawnBack.setOnClickListener { goBack() }
        binding.spawnRules.text = SpannableString("SERVER RULES").apply { setSpan(UnderlineSpan(), 0, length, 0) }
        binding.spawnRules.setOnClickListener { EndlessDocs.show(this, "Server Rules", EndlessDocs.RULES) }

        renderCards()
        loadOptions()
    }

    override fun onBack() = goBack()

    private fun goBack() {
        if (starting) return
        replaceActivity(CharacterActivity::class.java)
        finish()
    }

    private fun loadOptions() {
        val token = session.token
        val name = session.characterName
        if (token.isNullOrEmpty() || name.isNullOrEmpty()) { goBack(); return }

        binding.spawnProgress.visibility = View.VISIBLE
        binding.spawnCards.alpha = 0.4f
        lifecycleScope.launch {
            try {
                val o = EndlessApi.spawnOptions(token, name)
                available = o.available
                binding.spawnCoins.text = NumberFormat.getIntegerInstance(Locale.US).format(o.coins)
                if (o.jailed) showNotice("You are in jail: you will spawn in jail whatever you choose.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e   // ENRP FIX: screen was closed - not an error
            } catch (e: Exception) {
                // can't read the account: only the station is offered, the server decides the rest
                showNotice("Could not load your spawn points. Railway station is available.")
            } finally {
                loaded = true
                binding.spawnProgress.visibility = View.GONE
                binding.spawnCards.alpha = 1f
                renderCards()
            }
        }
    }

    private fun showNotice(text: String) {
        binding.spawnNotice.text = text
        binding.spawnNotice.visibility = View.VISIBLE
    }

    private fun renderCards() {
        val inflater = LayoutInflater.from(this)
        binding.spawnCards.removeAllViews()
        val gray = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.15f) })

        for (card in cards) {
            val v = inflater.inflate(R.layout.endless_item_spawn_card, binding.spawnCards, false)
            val tilt = v.findViewById<View>(R.id.card_tilt)
            val image = v.findViewById<ImageView>(R.id.card_image)
            val lock = v.findViewById<ImageView>(R.id.card_lock)
            val label = v.findViewById<TextView>(R.id.card_label)
            val open = available.getOrElse(card.id) { false }

            image.setImageResource(card.image)
            image.clipToOutline = true
            label.text = card.label

            // slanted, slightly perspective cards like the reference
            tilt.cameraDistance = 9000 * resources.displayMetrics.density
            tilt.rotationY = -16f
            tilt.rotation = 4f

            if (open) {
                image.colorFilter = null
                image.alpha = 1f
                label.alpha = 1f
                lock.visibility = View.GONE
            } else {
                image.colorFilter = gray
                image.alpha = 0.45f
                label.alpha = 0.55f
                lock.visibility = View.VISIBLE
            }

            v.setOnTouchListener { view, ev ->
                if (!open || !loaded || starting) return@setOnTouchListener false
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> tilt.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        tilt.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
                false
            }
            v.setOnClickListener {
                if (!loaded || starting) return@setOnClickListener
                if (!open) {
                    showNotice("${card.label.replace('\n', ' ')} is not available for this character.")
                    return@setOnClickListener
                }
                choose(card.id)
            }
            binding.spawnCards.addView(v)
        }
    }

    private fun choose(id: Int) {
        starting = true
        session.spawnChoice = id
        replaceActivity(LoadGameActivity::class.java) // loading starts now
        finish()
    }
}
