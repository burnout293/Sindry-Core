package io.github.burnout293.core

import io.github.burnout293.core.link.AppLink

/** Core answers its own questions like any other app of the family. */
class CoreLink : AppLink() {
    private val app get() = context!!.applicationContext as CoreApp

    override fun busy(): String? = if (app.fleet.state.value.busy) "une mise à jour est en cours" else null

    override fun lines() = listOf("Mises à jour : ${app.store.config.value.mode.label}", "Droit d’installer : ${if (app.fleet.allowed) "oui" else "non"}")

    override fun export() = app.store.export()

    override fun restore(text: String) = app.store.restore(text)
}
