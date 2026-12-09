package com.github.alondero.nestlin.session

import java.util.prefs.AbstractPreferences

internal class InMemoryPreferences : AbstractPreferences(null, "") {
    private val map: MutableMap<String, String> = mutableMapOf()
    private val children: MutableMap<String, AbstractPreferences> = mutableMapOf()

    override fun putSpi(key: String, value: String) { map[key] = value }
    override fun getSpi(key: String): String? = map[key]
    override fun removeSpi(key: String) { map.remove(key) }
    override fun keysSpi(): Array<String> = map.keys.toTypedArray()
    override fun childrenNamesSpi(): Array<String> = children.keys.toTypedArray()
    override fun childSpi(name: String): AbstractPreferences {
        val existing = children[name]
        if (existing != null) return existing
        val created = InMemoryPreferences()
        children[name] = created
        return created
    }
    override fun removeNodeSpi() {  }
    override fun syncSpi() {  }
    override fun flushSpi() {  }
}