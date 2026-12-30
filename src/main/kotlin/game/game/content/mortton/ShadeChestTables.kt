package game.content.mortton

/**
 * What the chests of the Shade catacombs hold, from the drop tables of the Old School wiki, without the items that
 * Luna lacks.
 *
 * @author cbartram
 */
object ShadeChestTables {

    /**
     * One reward of a metal tier: the item, how many, and its weight in each of the five colours of key, in the order of
     * their item numbers.
     */
    class Loot(val id: Int, val amount: IntRange, vararg val weights: Int)

    const val EASY_CLUE = -1
    const val MEDIUM_CLUE = -2
    const val HARD_CLUE = -3

    val BRONZE = listOf(
        Loot(1233, 1..1, 5073, 5072, 5070, 5069, 5067), // Black dagger(p)
        Loot(1353, 1..1, 6088, 6086, 6084, 6083, 6081), // Steel axe
        Loot(1225, 1..1, 4058, 4057, 4056, 4055, 4054), // Mithril dagger(p)
        Loot(1389, 1..1, 6088, 6086, 6084, 6083, 6081), // Magic staff
        Loot(1241, 1..1, 4058, 4057, 4056, 4055, 4054), // Steel spear
        Loot(1255, 1..1, 4058, 4057, 4056, 4055, 4054), // Steel spear(p)
        Loot(1424, 1..1, 3044, 3043, 3042, 3041, 3040), // Steel mace
        Loot(1325, 1..1, 3044, 3043, 3042, 3041, 3040), // Steel scimitar
        Loot(1281, 1..1, 4058, 4057, 4056, 4055, 4054), // Steel shortsword
        Loot(1361, 1..1, 1015, 1014, 1014, 1014, 1013), // Black axe
        Loot(1217, 1..1, 6088, 6086, 6084, 6083, 6081), // Black dagger
        Loot(1426, 1..1, 2029, 2029, 2028, 2028, 2027), // Black mace
        Loot(1209, 1..1, 5073, 5072, 5070, 5069, 5067), // Mithril dagger
        Loot(1295, 1..1, 33, 33, 33, 33, 33), // Steel longsword
        Loot(4580, 1..1, 33, 33, 33, 33, 33), // Black spear
        Loot(1141, 1..1, 5073, 5072, 5070, 5069, 5067), // Steel med helm
        Loot(562, 12..29, 14205, 13186, 13182, 13179, 10135), // Chaos rune
        Loot(1729, 1..1, 7102, 7100, 7098, 7097, 7094), // Amulet of defence
        Loot(1637, 1..1, 2028, 1014, 2028, 3041, 4054), // Sapphire ring
        Loot(2355, 3..3, 6088, 6086, 6084, 6083, 6081), // Silver bar
        Loot(2357, 3..3, 5073, 5072, 5070, 5069, 5067), // Gold bar
        Loot(2359, 3..3, 5073, 5072, 5070, 5069, 5067), // Mithril bar
        Loot(EASY_CLUE, 1..1, 2029, 2029, 2028, 2028, 2027)) // Clue scroll (easy)

    val STEEL = listOf(
        Loot(1311, 1..1, 744, 744, 744, 744, 743), // Steel 2h sword
        Loot(1339, 1..1, 4466, 4465, 4463, 4462, 4461), // Steel warhammer
        Loot(1365, 1..1, 3722, 3721, 3719, 3719, 3717), // Steel battleaxe
        Loot(1341, 1..1, 4466, 4465, 4463, 4462, 4461), // Black warhammer
        Loot(4580, 1..1, 1489, 1488, 1488, 1487, 1487), // Black spear
        Loot(1327, 1..1, 7443, 7441, 7439, 7437, 7435), // Black scimitar
        Loot(1283, 1..1, 2233, 2232, 2232, 2231, 2230), // Black shortsword
        Loot(1297, 1..1, 1489, 1488, 1488, 1487, 1487), // Black longsword
        Loot(1428, 1..1, 5210, 5209, 5207, 5206, 5204), // Mithril mace
        Loot(1243, 1..1, 2977, 2976, 2976, 2975, 2974), // Mithril spear
        Loot(1257, 1..1, 2977, 2976, 2976, 2975, 2974), // Mithril spear(p)
        Loot(1285, 1..1, 2233, 2232, 2232, 2231, 2230), // Mithril shortsword
        Loot(1211, 1..1, 2977, 2976, 2976, 2975, 2974), // Adamant dagger
        Loot(1227, 1..1, 744, 744, 744, 744, 743), // Adamant dagger(p)
        Loot(1097, 1..1, 3722, 3721, 3719, 3719, 3717), // Studded chaps
        Loot(1105, 1..1, 3722, 3721, 3719, 3719, 3717), // Steel chainbody
        Loot(1193, 1..1, 1489, 1488, 1488, 1487, 1487), // Steel kiteshield
        Loot(1151, 1..1, 5210, 5209, 5207, 5206, 5204), // Black med helm
        Loot(1143, 1..1, 2233, 2232, 2232, 2231, 2230), // Mithril med helm
        Loot(2361, 3..3, 4466, 4465, 4463, 4462, 4461), // Adamantite bar
        Loot(1639, 1..1, 1489, 1488, 1488, 1487, 1487), // Emerald ring
        Loot(1725, 1..1, 4466, 4465, 4463, 4462, 4461), // Amulet of strength
        Loot(562, 10..29, 8188, 8185, 8183, 8181, 8178), // Chaos rune
        Loot(561, 10..29, 11165, 10417, 9670, 8925, 8178), // Nature rune
        Loot(1520, 5..14, 7443, 7441, 7439, 7437, 7435), // Willow logs
        Loot(MEDIUM_CLUE, 1..1, 2233, 2232, 2232, 2231, 2230), // Clue scroll (medium)
        Loot(3470, 1..1, 60, 744, 1488, 2231, 2974)) // Fine cloth

    val BLACK = listOf(
        Loot(1381, 1..1, 709, 709, 709, 709, 708), // Staff of air
        Loot(1383, 1..1, 709, 709, 709, 709, 708), // Staff of water
        Loot(1385, 1..1, 709, 709, 709, 709, 708), // Staff of earth
        Loot(1387, 1..1, 709, 709, 709, 709, 708), // Staff of fire
        Loot(1315, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril 2h sword
        Loot(1343, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril warhammer
        Loot(1369, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril battleaxe
        Loot(1299, 1..1, 4256, 4255, 4253, 4252, 4251), // Mithril longsword
        Loot(1329, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril scimitar
        Loot(1331, 1..1, 1419, 1418, 1418, 1417, 1417), // Adamant scimitar
        Loot(1430, 1..1, 4256, 4255, 4253, 4252, 4251), // Adamant mace
        Loot(1287, 1..1, 1419, 1418, 1418, 1417, 1417), // Adamant shortsword
        Loot(1357, 1..1, 4256, 4255, 4253, 4252, 4251), // Adamant axe
        Loot(4580, 1..1, 2837, 2836, 2835, 2835, 2834), // Black spear
        Loot(1367, 1..1, 2128, 2127, 2127, 2126, 2125), // Black battleaxe
        Loot(1313, 1..1, 1419, 1418, 1418, 1417, 1417), // Black 2h sword
        Loot(1119, 1..1, 1419, 1418, 1418, 1417, 1417), // Steel platebody
        Loot(1107, 1..1, 3547, 3546, 3544, 3543, 3542), // Black chainbody
        Loot(1195, 1..1, 4256, 4255, 4253, 4252, 4251), // Black kiteshield
        Loot(1179, 1..1, 6384, 6382, 6380, 6378, 6376), // Black sq shield
        Loot(1077, 1..1, 1419, 1418, 1418, 1417, 1417), // Black platelegs
        Loot(1089, 1..1, 1419, 1418, 1418, 1417, 1417), // Black plateskirt
        Loot(1165, 1..1, 2128, 2127, 2127, 2126, 2125), // Black full helm
        Loot(1197, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril kiteshield
        Loot(1181, 1..1, 2837, 2836, 2835, 2835, 2834), // Mithril sq shield
        Loot(1159, 1..1, 4256, 4255, 4253, 4252, 4251), // Mithril full helm
        Loot(1071, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril platelegs
        Loot(1109, 1..1, 1419, 1418, 1418, 1417, 1417), // Mithril chainbody
        Loot(1145, 1..1, 1419, 1418, 1418, 1417, 1417), // Adamant med helm
        Loot(3470, 1..1, 4965, 5673, 6380, 7087, 7793), // Fine cloth
        Loot(1641, 1..1, 4965, 4964, 4962, 4961, 4959), // Ruby ring
        Loot(1727, 1..1, 1419, 1418, 1418, 1417, 1417), // Amulet of magic
        Loot(561, 10..29, 4682, 4680, 4679, 4677, 4676), // Nature rune
        Loot(560, 10..29, 3121, 3120, 3119, 3118, 3117), // Death rune
        Loot(1520, 5..14, 6809, 6382, 5954, 5528, 5101), // Willow logs
        Loot(1516, 5..14, 4540, 4255, 3970, 3685, 3401), // Yew logs
        Loot(MEDIUM_CLUE, 1..1, 2837, 2836, 2835, 2835, 2834), // Clue scroll (medium)
        Loot(3678, 1..1, 709, 709, 709, 709, 708)) // Flamtaer hammer

    val SILVER = listOf(
        Loot(1245, 1..1, 7218, 7215, 7212, 7208, 7205), // Adamant spear
        Loot(1259, 1..1, 7218, 7215, 7212, 7208, 7205), // Adamant spear(p)
        Loot(4580, 1..1, 3937, 3935, 3934, 3932, 3930), // Black spear
        Loot(1289, 1..1, 1969, 1968, 1967, 1966, 1965), // Rune shortsword
        Loot(1391, 1..1, 5906, 5903, 5900, 5898, 5895), // Battlestaff
        Loot(1345, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant warhammer
        Loot(1371, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant battleaxe
        Loot(1317, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant 2h sword
        Loot(1301, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant longsword
        Loot(1333, 1..1, 1312, 1312, 1311, 1311, 1310), // Rune scimitar
        Loot(1303, 1..1, 656, 656, 656, 655, 655), // Rune longsword
        Loot(1125, 1..1, 2625, 2624, 2622, 2621, 2620), // Black platebody
        Loot(1085, 1..1, 2625, 2624, 2622, 2621, 2620), // Mithril plateskirt
        Loot(1147, 1..1, 1969, 1968, 1967, 1966, 1965), // Rune med helm
        Loot(1111, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant chainbody
        Loot(1073, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant platelegs
        Loot(1091, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant plateskirt
        Loot(1199, 1..1, 1969, 1968, 1967, 1966, 1965), // Adamant kiteshield
        Loot(1123, 1..1, 1312, 1312, 1311, 1311, 1310), // Adamant platebody
        Loot(1183, 1..1, 1312, 1312, 1311, 1311, 1310), // Adamant sq shield
        Loot(1121, 1..1, 1312, 1312, 1311, 1311, 1310), // Mithril platebody
        Loot(1113, 1..1, 656, 656, 656, 655, 655), // Rune chainbody
        Loot(3470, 1..1, 10499, 11150, 11801, 12451, 13100), // Fine cloth
        Loot(1643, 1..1, 3937, 3935, 3934, 3932, 3930), // Diamond ring
        Loot(1731, 1..1, 1312, 1312, 1311, 1311, 1310), // Amulet of power
        Loot(560, 10..30, 5906, 5903, 5900, 5898, 5895), // Death rune
        Loot(565, 10..30, 3937, 3935, 3934, 3932, 3930), // Blood rune
        Loot(3678, 1..1, 7218, 7215, 7212, 7208, 7205), // Flamtaer hammer
        Loot(1516, 5..10, 1969, 1574, 1180, 786, 393), // Yew logs
        Loot(1514, 5..10, 1312, 1049, 787, 524, 262), // Magic logs
        Loot(HARD_CLUE, 1..1, 1312, 0, 1311, 1311, 1310)) // Clue scroll (hard)
}
