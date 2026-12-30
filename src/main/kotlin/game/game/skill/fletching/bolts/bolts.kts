package game.skill.fletching.bolts

import api.predef.*
import game.skill.fletching.darts.Dart
import game.skill.fletching.darts.DartMaking

// One gem or pearl per use: there is no tip-making menu.
for (tip in BoltTip.VALUES) {
    useItem(BoltTip.CHISEL).onItem(tip.source) { BoltFletching.shapeTips(plr, tip) }
}

// One set per use: there is no bolt-making menu.
for (bolt in Bolt.VALUES) {
    useItem(Bolt.BOLTS).onItem(bolt.tip) { BoltFletching.attach(plr, bolt) }
}

for (bolt in FeatheredBolt.entries) {
    useItem(Dart.FEATHER).onItem(bolt.unfinished) { DartMaking.makeBolts(plr, bolt) }
}
