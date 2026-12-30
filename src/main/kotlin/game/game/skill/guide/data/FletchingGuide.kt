package game.skill.guide.data

import game.skill.guide.skillGuide

/**
 * The Fletching guide. The levels match `Bow`, `Crossbow`, `Arrow`, `Dart`, `BoltTip`, `Bolt`, `FeatheredBolt`, `AcheyProduct`,
 * `BrutalArrow` and `OgreFletching`, and the arrow shaft levels match `Log`.
 */
val fletchingGuide = skillGuide("Fletching") {
    category("Bows") {
        row(5, 841, "Shortbow")
        row(10, 839, "Longbow")
        row(20, 843, "Oak shortbow")
        row(25, 845, "Oak longbow")
        row(35, 849, "Willow shortbow")
        row(40, 847, "Willow longbow")
        row(50, 853, "Maple shortbow")
        row(55, 851, "Maple longbow")
        row(65, 857, "Yew shortbow")
        row(70, 855, "Yew longbow")
        row(80, 861, "Magic shortbow")
        row(85, 859, "Magic longbow")
    }
    category("Arrows") {
        row(1, 52, "15 arrow shafts from logs")
        row(1, 53, "Headless arrows")
        row(1, 882, "Bronze arrows")
        row(15, 52, "30 arrow shafts from oak logs")
        row(15, 884, "Iron arrows")
        row(30, 52, "45 arrow shafts from willow logs")
        row(30, 886, "Steel arrows")
        row(45, 52, "60 arrow shafts from maple logs")
        row(45, 888, "Mithril arrows")
        row(60, 52, "75 arrow shafts from yew logs")
        row(60, 890, "Adamant arrows")
        row(75, 52, "90 arrow shafts from magic logs")
        row(75, 892, "Rune arrows")
    }
    category("Darts") {
        row(1, 806, "Bronze darts")
        row(22, 807, "Iron darts")
        row(37, 808, "Steel darts")
        row(52, 809, "Mithril darts")
        row(67, 810, "Adamant darts")
        row(81, 811, "Rune darts")
    }
    category("Crossbows") {
        row(9, 8071, "Wooden stock from logs")
        row(9, 8060, "Bronze crossbow")
        row(24, 8073, "Oak stock from oak logs")
        row(24, 8062, "Blurite crossbow")
        row(39, 8075, "Willow stock from willow logs")
        row(39, 8063, "Iron crossbow")
        row(46, 8077, "Teak stock from teak logs")
        row(46, 8065, "Steel crossbow")
        row(54, 8079, "Maple stock from maple logs")
        row(54, 8067, "Mithril crossbow")
        row(61, 8081, "Mahogany stock from mahogany logs")
        row(61, 8069, "Adamant crossbow")
        row(69, 8083, "Yew stock from yew logs")
        row(69, 8024, "Rune crossbow")
    }
    category("Bolts") {
        row(17, 45, "Opal bolttips")
        row(17, 879, "Opal bolts")
        row(34, 46, "Pearl bolttips")
        row(34, 880, "Pearl bolts")
        row(39, 8026, "Iron bolts")
        row(46, 8027, "Steel bolts")
        row(51, 881, "Barbed bolts")
        row(54, 8028, "Mithril bolts")
        row(61, 8029, "Adamant bolts")
        row(69, 8030, "Runite bolts")
    }
    category("Ogre") {
        row(5, 2864, "Ogre arrow shafts")
        row(5, 2861, "Wolfbone arrowtips")
        row(5, 2866, "Ogre arrows")
        row(7, 4773, "Bronze brutal arrows")
        row(18, 4778, "Iron brutal arrows")
        row(30, 4827, "Comp ogre bow")
        row(33, 4783, "Steel brutal arrows")
        row(38, 4788, "Black brutal arrows")
        row(49, 4793, "Mithril brutal arrows")
        row(62, 4798, "Adamant brutal arrows")
        row(77, 4803, "Rune brutal arrows")
    }
}
