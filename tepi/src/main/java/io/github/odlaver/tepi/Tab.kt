package io.github.odlaver.tepi

// Pages of the open island, default order
enum class Tab(val id: String, val icon: Icon, val title: Int, val short: Int = title) {
    Home("home", Icon.Home, R.string.home),
    Music("music", Icon.Music, R.string.music),
    Shelf("shelf", Icon.Shelf, R.string.shelf),
    Quick("quick", Icon.Sliders, R.string.tab_quick, R.string.tab_quick_short),
    Timer("timer", Icon.Timer, R.string.t_timer),
    Agenda("agenda", Icon.Calendar, R.string.tab_agenda),
    Prayer("prayer", Icon.Moon, R.string.tab_prayer),
    Notes("notes", Icon.Note, R.string.notes),
    Agents("agents", Icon.Laptop, R.string.tab_agents, R.string.tab_agents_short);

    companion object {
        private const val ORDER = "tabs.order"
        private const val OFF = "tabs.off"

        fun of(id: String) = entries.firstOrNull { it.id == id }

        private fun ids(prefs: Prefs, key: String) = prefs.str(key, "").split(',').filter { it.isNotEmpty() }

        // Saved order, then tabs newer than it
        fun order(prefs: Prefs): List<Tab> {
            val saved = ids(prefs, ORDER).mapNotNull { of(it) }.distinct()
            return listOf(Home) + (saved + entries.filter { it !in saved }).filter { it != Home }
        }

        fun on(prefs: Prefs, t: Tab) = t == Home || t.id !in ids(prefs, OFF)

        fun set(prefs: Prefs, t: Tab, on: Boolean) = prefs.set(OFF, (ids(prefs, OFF) - t.id + if (on) emptyList() else listOf(t.id)).joinToString(","))

        // Swap places with a neighbour
        fun move(prefs: Prefs, t: Tab, by: Int) {
            val list = order(prefs).toMutableList()
            val i = list.indexOf(t)
            val to = i + by
            if (t == Home || to < 1 || to >= list.size) return
            list[i] = list[to]
            list[to] = t
            prefs.set(ORDER, list.joinToString(",") { it.id })
        }
    }
}

// What a finger just did
enum class Step { Open, Page, Menu, Close }
