package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The random encounters, copied from the server's app/static/sprites.js (server v0.14), for the widget
 * "Boss & Begegnung" (widget/BossWidget.kt). A new one on the server: copy its grid here too; until then the
 * widget shows only its text (data/BossWidget.kt).
 */
val GAME_SPRITES = mapOf(
    "enc_fairy" to listOf(
        "......vvvv......", ".99..vyyyyv..99.", "9pp9vyyyyyyv9pp9", "9pwpksksskskpwp9", "9pppkssrrsskppp9", ".9ppkksssskkpp9.",
        "..99zwwwwwwz99..", "....zwpwwpwz....", "...xswwwwwwsx...", "..yvzwwwwwwkz...", "..n.zwwwwwwwwz..", ".n..9pppppppp9..",
        "....9999999999..", "......xs..sx....", "......xx..xx....",
    ),
    "enc_spring" to listOf(
        "......33.......", ".....3bb3......", "....3bwbb3.....", "..w..3bb3..w...", ".wbw.3bb3.wbw..", "..w.33bb33..w..",
        ".77kbbbbbbkk7..", "7aabbwbbbbwbaa7", "7aAbbbbwbbbbAa7", "7aaAbbbbbbbAaa7", "5AaaaaaaaaaaaA5", "7aAaaAaaaAaaAa7",
        ".5AAAAAAAAAAA5.", "..55555555555..",
    ),
    "enc_witch" to listOf(
        "............00....", ".........00PP0....", ".......0PPPP0.....", ".....0PPPPPPP0....",
        ".0001yyyyyyyyk000.", "0PPPPPPPPPPPPPPPP0", "000kNNNNNNNNNNk000", "...2NkksssskkN2...",
        "...tskwsssskwst...", "...uSssssssssSu...", "...tsssskksssst...", "....uSssssssSu....",
        ".....ukSSSSku.....", "....0kPPPPPPk0....", "...0PPPPPPPPPP0...", "...0PPPPPPPPPP0...",
        "..0PkPPPPPPPPkP0..", "..0PkPPPPPPPPkP0..", "..0PkPPPPPPPPkP0..", "..tskyyyyyyyykst..",
        "..tt0PPPPPPPP0tt..", ".....0PPPPPP0.....", ".....3LLkkLL3.....", ".....3LLkkLL3.....",
        "....4FFFkkFFF4....", "....4444444444....",
    ),
    "enc_smith" to listOf(
        "...tttttttt.....", "..tsssssssst....", ".tsssssssssst...", ".tsnssssssnst...",
        ".tskksssskkst...", ".tskwsssskwst...", ".uSssssssssSu...", ".2NNNNkkNNNN2...",
        "..NNNNNNNNNN....", "...NNNNNNNN.5555", "..6kNNNNNNk6kaa5", ".6nnnnnnnnnnkAA7",
        ".6nNnnnnnnNnkkk6", "6nknnnnnnnnknkn.", "6nkNnnnnnnNknkn.", "6nkNNNNNNNNknkn.",
        "tskaaaaaaaakskn.", "tt6nnnnnnnn6t6..", "...2NNNNNN2.....", "...3LLkkLL3.....",
        "...3LLkkLL3.....", "..4FFFkkFFF4....", "..4444444444....",
    ),
    "enc_veteran" to listOf(
        "...55555555...", "..5aaaaaaaa5..", ".5aaaaaaaaaa5.", ".5kkkkkkkkkk5.",
        ".5akksssskka5.", ".tskksssskwst.", ".uSssssssssSu.", ".8wwwwkkwwww8.",
        "..wwwwwwwwww..", "...8wwwwww8...", "..5kaaaaaak5..", ".5aaaaaaaaaa5.",
        ".5aAaaaaaaAa5.", "5akaaaaaaaaka5", "5akAaaaaaaAka5", "5akAAAAAAAAka5",
        "tskRRRRRRRRkst", "tt5aaaaaaaa5tt", "...7AAAAAA7...", "...7AAkkAA7...",
        "...7AAkkAA7...", "..4FFFkkFFF4..", "..4444444444..",
    ),
    "enc_kobold" to listOf(
        "....0........", "...0r0.......", "..0rrr0......", ".0rrrrr0.....", "0rrrrrrr0....", "0kkkkkkk0....", "xsksssksx....",
        "xsssosssx....", "zwwwwwwwz....", ".zwwwwwz..vv.", "2gkwwwkg2vyyv", "2ggkwkggsvyyv", "2ggggggg2.vv.", ".2gggggg2....",
        ".4NN22NN4....", "4444..4444...",
    ),
    "enc_librarian" to listOf(
        "......22......", ".....2NN2.....", "...22kkkk22...", "..2NNNNNNNN2..",
        ".2NNNNNNNNNN2.", ".2NNNNNNNNNN2.", ".5akkaaaakka5.", ".tskwsssskwst.",
        ".uSssssssssSu.", ".tsssskksssst.", "..uSssssssSu..", "...ukSSSSku...",
        "..0kPPPPPPk0..", ".0PPPPPPPPPP0.", ".0PPPPPPPPPP0.", "0PkPPPPPPPPkP0",
        "0PkPPPPPPPPkP0", "0PkkkkkkkkkkP0", "tskbwbbbbwbkst", "ttkbbbbbbbbktt",
        "..9kkkkkkkk9..", "...3LLkkLL3...", "...3LLkkLL3...", "..4FFFkkFFF4..",
        "..4444444444..",
    ),
    "enc_playmate" to listOf(
        "..zz.....zz.....", ".zwwz...zwwz....", ".zwp9...zwp9....", ".zwp9...zwp9....", ".zwwzzzzzwwz....", "zwwwwwwwwwwwz...",
        "zwwkwwwwkwwwz...", "zwwwwppwwwwwz..z", "zwwwwwwwwwwwz.zw", ".zwwwwwwwwwwzzwz", ".zwwwwwwwwwwwwz.", ".zwwwzwwwwzwwz..",
        ".zzzz.zzzz.zzz..",
    ),
    "enc_dig" to listOf(
        "..w..........w..", ".....vvvvv......", "....vyyyyyv.....", "....vyYyyyv.....", "....vyYyyyv..w..", ".....v8vvv......",
        "................", "......4444......", "....44NNNN44....", "...4NNnNNnNN4...", "..4NNNNNNNNNN4..", ".4NnNNNNNnNNNN4.",
        "4NNNNNNnNNNNNNN4", "4444444444444444",
    ),
    "enc_healer" to listOf(
        "...8888888888....", "..8wwwwwwwwww8...", ".8wwwwwwwwwwww8..", "8wkwawwwwwwawkw8.",
        "8wkwkksssskkwkw8.", "8wkskwsssskwskw8.", "8wkSssssssssSkw8.", "8wksssskksssskw8.",
        ".8tuSssssssSu88..", "....ukSSSSku.....", "...8kwwwwwwk8....", "..8wwwwwwwwww8...",
        "..8wawwwwwwaw8...", ".8wkwwwwwwwwkw8..", ".8wkawwwwwwakw8..", ".8wkaaaaaaaakkkxx",
        ".tskggggggggkknrx", ".tt8wwwwwwww8knn6", "....5aaaaaa5.6666", "....3LLkkLL3.....",
        "....3LLkkLL3.....", "...4FFFkkFFF4....", "...4444444444....",
    ),
    "enc_trader" to listOf(
        "....6666666666....", "....6nnnnnnnn6....", "....1yyyyyyyy1....", "kkk6kkkkkkkkkk6kkk",
        "...6nnnnnnnnnn6...", "...6nNnnnnnnNn6...", "...6nkksssskkn6...", "...tskwsssskwst...",
        "...uSssssssssSu...", "...tsssskksssst...", "....uSssssssSu....", ".....ukSSSSku.....",
        "....XkggggggkX....", "...XggggggggggX...", "...XgGggggggGgX...", "..XgkggggggggkgX..",
        "..XgkGggggggGkgX..", "..XgkGGGGGGGGkgX..", "..tskyyyyyyyykst..", "..ttXggggggggXtt..",
        ".....zGGGGGGz.....", ".....3LLkkLL3.....", ".....3LLkkLL3.....", "....4FFFkkFFF4....",
        "....4444444444....",
    ),
    "enc_trainer" to listOf(
        "......xx.......", ".....xrrx......", ".....xrrx......", "..555kkkk555...",
        ".5aaaaaaaaaa5..", ".7AAAAAAAAAA7..", ".5aAaaaaaaAa5..", ".5akksssskka5..",
        ".tskwsssskwst..", ".uSssssssssSk8.", ".tsssskksssskw8", "..uSssssssSukw8",
        "...ukSSSSku.8w8", "..ZkRRRRRRkZkw8", ".ZRRRRRRRRRRkw8", ".ZRRRRRRRRRRkw8",
        "ZRkRRRRRRRRkkw8", "ZRkRRRRRRRRkkw8", "ZRkRRRRRRRRkky1", "tskyyyyyyyykst.",
        "ttZRRRRRRRRZtt.", "...ZRRRRRRZ....", "...7AAkkAA7....", "...7AAkkAA7....",
        "..4FFFkkFFF4...", "..4444444444...",
    ),
    "enc_apprentice" to listOf(
        "..vvvvvvvvv.....", ".vBBBBBBBBkk....", "kkkkkkkkkkkk1...", ".1yYyyyyyyYy1...",
        ".1ykksssskky1...", ".tskwsssskwst...", ".uSssssssssSu...", ".tsssskksssst...",
        "..uSssssssSu....", "...ukSSSSku.....", "..VkooooookV....", ".VooooooooooV...",
        ".VoRooooooRoV...", "VokooooooookoV..", "VokRooooooRkoV..", "VokRRRRRRRRkoV..",
        "tsknnnnnnnnkkk66", "ttVooooooooknyn6", "...ZRRRRRRk66166", "...3LLkkLL3.....",
        "...3LLkkLL3.....", "..4FFFkkFFF4....", "..4444444444....",
    ),
    "enc_map" to listOf(
        "xxxxxxxxxxxx44", "xsssssssssssN4", "xsYYsssssssssx", "xssYssssrsrssx", "xsssYssssrsssx", "xssssYssrsrssx",
        "xsssssYssssssx", "xssssYsssssssx", "xsssYssssssssx", "xssYsssssgsgsx", "xsYsssssgGgGsx", "xsssssssssssN4",
        "xxxxxxxxxxxx44",
    ),
    "enc_bounty" to listOf(
        "xxxxxxxxxxxx", "xssssssssssx", "xsYYYYYYYYsx", "xssssssssssx", "xssskkkksssx", "xsskNNNNkssx", "xsskNkkNkssx",
        "xsskNNNNkssx", "xssskkkksssx", "xssssssssssx", "xssyyyyyyssx", "xssssssssssx", "xxxxxnnxxxxx", "....6nn6....",
        "....6nn6....", "...666666...",
    ),
    "enc_bard" to listOf(
        "............8w8", "...........8ww8", "..00000000.8w8.", ".0PPPPPPPP0....",
        "0PPPPPPPPPPP0..", ".VooooooooooV..", ".VoRooooooRoV..", ".VokksssskkoV..",
        ".tskwsssskwst..", ".uSssssssssSu..", ".tsssskksssst..", "..uSssssssSu...",
        "...ukSSSSku....", "..XkggggggkX...", ".XggggggggggX..", ".XgGggggggGgX..",
        "XgkggggggggkgX.", "XgkGggggggGkgX.", "XgkGGGGGGGGkgX.", "tskyyyyyyyykst.",
        "ttXggggggggXtt.", "...zGGGGGGz....", "...3LLkkLL3....", "...3LLkkLL3....",
        "..4FFFkkFFF4...", "..4444444444...",
    ),
    "enc_star" to listOf(
        ".........v...", "........vyv..", "......vvyyyvv", "......vyyyyyv", ".......vyyyv.", ".......vyvyv.", ".....Y.vv.vv.",
        "....YY.......", "...Yo........", "..Yo.........", ".Yo..........", "Y............",
    ),
    "enc_letter" to listOf(
        "777zzzzzzzz777", "7aawwwwwwwwaa7", "zwwaawwwwaawwz", "zwwwwakkawwwwz", "zwwwwkrrkwwwwz", "zwwwkrRrrkwwwz",
        "zwwwwkrrkwwwwz", "zwwwwwkkwwwwwz", "zwwwwwwwwwwwwz", "5AAAAAAAAAAAA5", "55555555555555",
    ),
    "enc_robber" to listOf(
        "...2222222222....", "..2NNNNNNNNNN2...", ".2NNNNNNNNNNNN2..", "2NkNNNNNNNNNNkN2.",
        "2NkNkksssskkNkN2.", "2NkkkwkkkkkwkkN2.", "2NkSssssssssSkN2.", "2NksssskksssskN2.",
        ".2tuSssssssSu22..", "....ukSSSSku.....", "...2kNNNNNNk2....", "..2NNNNNNNNNN25..",
        "..2NNNNNNNNNNka5.", ".2NkNNNNNNNNkka5.", ".2NkNNNNNNNNkka5.", ".2NkNNNNNNNNkkyy1",
        ".tskkkkkkkkkkst..", ".tt2NNNNNNNN2tt..", "....2NNNNNN2.....", "....2kkkkkk2.....",
        "....4kkkkkk4.....", "...4FFFkkFFF4....", "...4444444444....",
    ),
    "enc_rival" to listOf(
        "......xxxxxxxx....", ".....xrrrrrrrrx...", "....xrrrrrrrrrrx..", "....xrRrrrrrrRrx..",
        "....xrkksssskkrx..", "....tskwsssskwst..", "....uSssssssssSk8.", "....tsssskksssskw8",
        ".....uSssssssSukw8", "......ukSSSSku.8w8", ".....ZkRRRRRRkZkw8", "....ZRRRRRRRRRRkw8",
        "5555kkRRRRRRRRRkw8", "5aaaakRRRRRRRRkkw8", "5aRRakRRRRRRRRkkw8", "5aRRakRRRRRRRRkky1",
        "5aaaakyyyyyyyykst.", ".5aa5ZRRRRRRRRZtt.", "..55..ZRRRRRRZ....", "......3LLkkLL3....",
        "......3LLkkLL3....", ".....4FFFkkFFF4...", ".....4444444444...",
    ),
    "enc_cauldron" to listOf(
        "....p...p.......", ".....p.p..p.....", "...p..p..p......", "..522122221225..", ".5AggGggggGggA5.", "55kkkkkkkkkkkk55",
        ".5AAAAAAAAAAAA5.", "5AAaAAAAAAAAAAA5", "5AaAAAAAAAAAAAA5", "5AAAAAAAAAAAAAA5", ".5AAAAAAAAAAAA5.", "..55kkkkkkkk55..",
        "...r.ro..or.r...", "..orrrorrorrro..",
    ),
    "enc_goblin" to listOf(
        ".....222222......", "2..22gggggg22..2.", "2g2gggggggggg2g2.", ".2ggkykggkykgg2..", "..2ggggGGgggg2...",
        "..2ggwkwwkwgg2...", "...22gggggg22....", "....2NNNNNN2.....", "...2gkNNNNkg2zzzz", "..2gk.kNNk.kkwwz.",
        "..22..kNNk.kwkwz.", "....4NN44NNkwwkz.", "....4N4..4Nkzzzz.", "...444....44z....",
    ),
    // The hero's body with a straw hat, in green ([FRIEND_COLORS])
    "enc_friend" to listOf(
        "......YYYYYYYY......", ".....YyyyyyyyyY.....", ".....YrrrrrrrrY.....", "..YYYyyyyyyyyyyYYY..",
    ) + SPRITES.getValue("hero").drop(4),
)

/** The animal friend's clothes; the rest is colored like the hero (SPRITE_COLORS in sprites.js). */
val FRIEND_COLORS = mapOf('c' to Color(0xFF2FBF71), 'C' to Color(0xFF1E8A50), 'd' to Color(0xFF1A693E), 'D' to Color(0xFF114C2C))

/**
 * Visiting people (ENC_PEOPLE_COLORS in sprites.js): their outline is a darker tone of the part next to
 * it, one letter per part. The page gives each visit a skin tone by chance; the widget keeps the default.
 */
val ENC_PEOPLE_COLORS = mapOf(
    '0' to Color(0xFF433461), '1' to Color(0xFF876C24), '2' to Color(0xFF322014), '3' to Color(0xFF322014),
    '4' to Color(0xFF201713), '5' to Color(0xFF555A64), '6' to Color(0xFF4C3220), '7' to Color(0xFF333742),
    '8' to Color(0xFF808084), '9' to Color(0xFF294664), 't' to Color(0xFF856B55), 'u' to Color(0xFF775843),
    'S' to Color(0xFFD9A07A), 'L' to Color(0xFF5A3A24), 'F' to Color(0xFF3B2A22), 'x' to Color(0xFF7C281A),
    'X' to Color(0xFF1A693E), 'z' to Color(0xFF114C2C), 'Z' to Color(0xFF56170E), 'v' to Color(0xFF182B44),
    'V' to Color(0xFF844C21),
)

/** The encounters drawn with [ENC_PEOPLE_COLORS] (SPRITE_COLORS in sprites.js). */
val ENC_PEOPLE = setOf(
    "enc_witch", "enc_healer", "enc_smith", "enc_veteran", "enc_trader", "enc_trainer", "enc_bard", "enc_librarian",
    "enc_apprentice", "enc_robber", "enc_rival",
)

/**
 * The streak's flame (the icon "fire" in sprites.js) with two empty rows above it, and how it flares up
 * once (widget/StreakWidget.kt): higher, with sparks, and back.
 */
val FLAME = listOf(".......", ".......", "...r...", "..rr...", "..ror.r", ".rooorr", "roooyor", "royyyor", ".rrrrr.")
val FLAME_FLARE = listOf(
    listOf(".......", "...r...", "..rr..r", "..ror.r", ".rooorr", ".royorr", "rooyyor", "royyyor", ".rrrrr."),
    listOf("...y..y", "y..r...", "..ror.r", ".rooorr", ".royorr", "rooyyor", "royyyor", "ryywyyr", ".rrrrr."),
    listOf(".......", "...r...", "..rr..r", "..ror.r", ".rooorr", ".royorr", "rooyyor", "royyyor", ".rrrrr."),
)

private val HAMMER = listOf(
    ".64444442.", "6waaaaaaA2", "4aaaaaaAA2", "4aaaaaaAA2", "2AAAAAAAA2", ".223nN122.", "...3nN1...", "...7yY5...",
    "...3nN1...", "...3nN1...", "...3nN1...", "....31....",
)

/** The hammer of a task in progress, upright and struck down (turned a quarter), both 12 × 12 (widget/ProjectWidget.kt). */
val HAMMER_STRIKE = listOf(
    HAMMER.map { ".$it." },
    List(2) { ".".repeat(12) } + HAMMER[0].indices.reversed().map { x -> HAMMER.map { it[x] }.joinToString("") },
)

/** Every picture the widgets can draw, by name. */
val ALL_SPRITES = SPRITES + GAME_SPRITES + CREATURE_SPRITES
