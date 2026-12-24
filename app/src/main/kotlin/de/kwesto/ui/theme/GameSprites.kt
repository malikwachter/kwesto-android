package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The bosses and the random encounters, copied from the server's app/static/sprites.js (server v0.10),
 * for the widget "Boss & Begegnung" (widget/BossWidget.kt). A new boss or encounter on the server: copy
 * its grid here too; until then the widget shows a known one (data/BossWidget.kt).
 */
val GAME_SPRITES = mapOf(
    "slime" to listOf(
        "................", "......kkkk......", "....kkggggkk....", "...kggggggggk...",
        "..kggwkggwkggk..", "..kggwkggwkggk..", "..kggggggggggk..", ".kggggkkkkggggk.",
        ".kgggkrrrrkgggk.", ".kggggggggggggk.", "kGgggggggggggGGk", "kGGGGGGGGGGGGGGk",
        ".kkkkkkkkkkkkkk.",
    ),
    "golem" to listOf(
        "....kkkkkkkk....", "...kaaaaaaaak...", "...kayaaaayak...", "...kaaaaaaaak...",
        "...kaAkkkkAak...", ".kkkaaaaaaaakkk.", "kaaakaabbaakaaak", "kaaakabbbbakaaak",
        "kaaakaabbaakaaak", "kAAkkaaaaaakkAAk", "....kaaaaaak....", "....kaak.kaak...",
        "...kAAAk.kAAAk..", "...kkkkk.kkkkk..",
    ),
    "dragon" to listOf(
        "..k.........k...", "..kk.......kk...", "..krk.....krk...", "...krrrrrrrrk...",
        "...kryrrrryrk...", "...krrrrrrrrk...", "....krrrrrrk....", "..kkkrrrrrrkkk..",
        ".krrkrryyrrkrrk.", "krrrkryyyyrkrrrk", "kRRkkryyyyrkkRRk", "....krryyrrk....",
        "....krrrrrrkk...", "...krrk..krrk.kk", "...kkk....kkk...",
    ),
    "hydra" to listOf(
        ".kk....kk....kk.", "kppk..kppk..kppk", "kpyk..kpyk..kpyk", ".kpk...kpk..kpk.",
        "..kpk..kpk.kpk..", "...kpkkkpkkpk...", "....kppppppk....", "...kppwpwpppk...",
        "..kpwpwpwpwppk..", "..kppppppppppk..", "..kPPPPPPPPPPk..", "...kPPk..kPPk...",
        "...kkkk..kkkk...",
    ),
    "ghost" to listOf(
        ".....kkkkkk.....", "....kwwwwwwk....", "...kwwwwwwwwk...", "..kwwkkwwkkwwk..",
        "..kwwkkwwkkwwk..", "..kwwwwwwwwwwk..", "..kwwwwkkwwwwk..", "..kwwwkwwkwwwk..",
        "..kwwwwwwwwwwk..", "..kwwwwwwwwwwk..", "..kwwwwwwwwwwk..", "..kwwkwwwkwwwk..",
        "..kk.kk.kk.kkk..",
    ),
    "enc_fairy" to listOf(
        "......kkkk......", ".kk..kyyyyk..kk.", "kppkkyyyyyykkppk", "kpwpksksskskpwpk",
        "kpppkssrrsskpppk", ".kppkksssskkppk.", "..kkkwwwwwwkkk..", "....kwpwwpwk....",
        "...kswwwwwwsk...", "..ykkwwwwwwkk...", "..n.kwwwwwwwwk..", ".n..kppppppppk..",
        "....kkkkkkkkkk..", "......ks..sk....", "......kk..kk....",
    ),
    "enc_spring" to listOf(
        "......kk.......", ".....kbbk......", "....kbwbbk.....", "..w..kbbk..w...",
        ".wbw.kbbk.wbw..", "..w.kkbbkk..w..", ".kkkbbbbbbkkk..", "kaabbwbbbbwbaak",
        "kaAbbbbwbbbbAak", "kaaAbbbbbbbAaak", "kAaaaaaaaaaaaAk", "kaAaaAaaaAaaAak",
        ".kAAAAAAAAAAAk.", "..kkkkkkkkkkk..",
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
        "....k........", "...krk.......", "..krrrk......", ".krrrrrk.....",
        "krrrrrrrk....", "kkkkkkkkk....", "ksksssksk....", "ksssosssk....",
        "kwwwwwwwk....", ".kwwwwwk..kk.", "kgkwwwkgkkyyk", "kggkwkggskyyk",
        "kgggggggk.kk.", ".kggggggk....", ".kNNkkNNk....", "kkkk..kkkk...",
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
        "..kk.....kk.....", ".kwwk...kwwk....", ".kwpk...kwpk....", ".kwpk...kwpk....",
        ".kwwkkkkkwwk....", "kwwwwwwwwwwwk...", "kwwkwwwwkwwwk...", "kwwwwppwwwwwk..k",
        "kwwwwwwwwwwwk.kw", ".kwwwwwwwwwwkkwk", ".kwwwwwwwwwwwwk.", ".kwwwkwwwwkwwk..",
        ".kkkk.kkkk.kkk..",
    ),
    "enc_dig" to listOf(
        "..w..........w..", ".....kkkkk......", "....kyyyyyk.....", "....kyYyyyk.....",
        "....kyYyyyk..w..", ".....kkkkk......", "................", "......kkkk......",
        "....kkNNNNkk....", "...kNNnNNnNNk...", "..kNNNNNNNNNNk..", ".kNnNNNNNnNNNNk.",
        "kNNNNNNnNNNNNNNk", "kkkkkkkkkkkkkkkk",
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
        "kkkkkkkkkkkkkk", "ksssssssssssNk", "ksYYsssssssssk", "kssYssssrsrssk",
        "ksssYssssrsssk", "kssssYssrsrssk", "ksssssYssssssk", "kssssYsssssssk",
        "ksssYssssssssk", "kssYsssssgsgsk", "ksYsssssgGgGsk", "ksssssssssssNk",
        "kkkkkkkkkkkkkk",
    ),
    "enc_bounty" to listOf(
        "kkkkkkkkkkkk", "kssssssssssk", "ksYYYYYYYYsk", "kssssssssssk",
        "kssskkkksssk", "ksskNNNNkssk", "ksskNkkNkssk", "ksskNNNNkssk",
        "kssskkkksssk", "kssssssssssk", "kssyyyyyyssk", "kssssssssssk",
        "kkkkknnkkkkk", "....knnk....", "....knnk....", "...kkkkkk...",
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
        ".........k...", "........kyk..", "......kkyyykk", "......kyyyyyk",
        ".......kyyyk.", ".......kykyk.", ".....Y.kk.kk.", "....YY.......",
        "...Yo........", "..Yo.........", ".Yo..........", "Y............",
    ),
    "enc_letter" to listOf(
        "kkkkkkkkkkkkkk", "kaawwwwwwwwaak", "kwwaawwwwaawwk", "kwwwwakkawwwwk",
        "kwwwwkrrkwwwwk", "kwwwkrRrrkwwwk", "kwwwwkrrkwwwwk", "kwwwwwkkwwwwwk",
        "kwwwwwwwwwwwwk", "kAAAAAAAAAAAAk", "kkkkkkkkkkkkkk",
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
        "....p...p.......", ".....p.p..p.....", "...p..p..p......", "..kkkkkkkkkkkk..",
        ".kAggGggggGggAk.", "kkkkkkkkkkkkkkkk", ".kAAAAAAAAAAAAk.", "kAAaAAAAAAAAAAAk",
        "kAaAAAAAAAAAAAAk", "kAAAAAAAAAAAAAAk", ".kAAAAAAAAAAAAk.", "..kkkkkkkkkkkk..",
        "...r.ro..or.r...", "..orrrorrorrro..",
    ),
    "enc_goblin" to listOf(
        ".....kkkkkk......", "k..kkggggggkk..k.", "kgkggggggggggkgk.", ".kggkykggkykggk..",
        "..kggggGGggggk...", "..kggwkwwkwggk...", "...kkggggggkk....", "....kNNNNNNk.....",
        "...kgkNNNNkgkkkkk", "..kgk.kNNk.kkwwk.", "..kk..kNNk.kwkwk.", "....kNNkkNNkwwkk.",
        "....kNk..kNkkkkk.", "...kkk....kkk....",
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

/** Every picture the widgets can draw, by name. */
val ALL_SPRITES = SPRITES + GAME_SPRITES
