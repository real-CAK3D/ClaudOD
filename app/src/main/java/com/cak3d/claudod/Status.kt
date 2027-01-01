package com.cak3d.claudod

/** What the notification says that is there all the time. No clock and no Android in here. */
data class Status(val title: String, val text: String, val chip: String?) {
    companion object {
        /** What Claude Code says while it is at it, and a few of Clawd's own. */
        val DOING = ("Accomplishing Actualizing Baking Booping Brewing Calculating Cerebrating Channelling Churning Clauding Coalescing Cogitating Combobulating Computing Concocting Conjuring Considering Contemplating " +
            "Cooking Crafting Creating Crunching Deciphering Deliberating Discombobulating Divining Effecting Elucidating Enchanting Envisioning Finagling Flibbertigibbeting Forging Forming Frolicking Generating " +
            "Germinating Hatching Herding Honking Hustling Ideating Imagining Incubating Inferring Jiving Manifesting Marinating Meandering Moseying Mulling Mustering Musing Noodling Percolating Perusing " +
            "Philosophising Pondering Pontificating Processing Puttering Puzzling Reticulating Ruminating Scheming Schlepping Shimmying Shucking Simmering Smooshing Spelunking Spinning Stewing Sussing Synthesizing " +
            "Thinking Tinkering Transmuting Unfurling Unravelling Vibing Wandering Whirring Wibbling Wizarding Working Wrangling " +
            "Scuttling Tiptoeing Hat-adjusting Glass-tapping").split(" ")

        /** `turn` picks the word. `waits` and `works` are the names of the chats, or nulls for those that are not to be named. */
        fun of(waits: List<String?>, works: List<String?>, turn: Int, isQuiet: Boolean): Status {
            fun names(all: List<String?>, one: String, more: String) = all.filterNotNull().let { n -> if (n.size < all.size) if (all.size == 1) one else "${all.size} $more" else if (n.size > 3) n.take(3).joinToString(", ") + " and ${n.size - 3} more" else n.joinToString(", ") }
            return when {
                waits.isNotEmpty() -> Status("Claude needs you", names(waits, "A chat waits for your answer", "chats wait for your answer"), "You!")
                works.isNotEmpty() -> Status(DOING[Math.floorMod(turn, DOING.size)] + "…", names(works, "A chat is at work", "chats are at work"), "${works.size} busy")
                isQuiet -> Status("Shh…", "Clawd keeps quiet for a while. News still lands here.", null)
                else -> Status("Clawd is on deck", "Nothing going on. He comes by when Claude needs you.", null)
            }
        }
    }
}
