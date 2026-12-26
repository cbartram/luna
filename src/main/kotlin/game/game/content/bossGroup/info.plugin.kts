package game.content.bossGroup

import api.plugin.dsl.plugin

plugin {
    name = "Boss Groups"
    description =
        """
        A plugin that lets players call a group of bots together to fight a boss.
        -> ::group opens the menu: the boss, the number of bots and the meeting place
        -> ::group go, ::group who, ::group leave and ::group disband do the same as the menu of a group
        """
    version = "1.0"
    authors += "cbartram"
}
