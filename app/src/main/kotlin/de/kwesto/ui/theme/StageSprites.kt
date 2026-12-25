package de.kwesto.ui.theme

/** The hills repeat along the horizon: how high they are, column by column ("x" gets the color of the land). */
private val HILL_LINE = intArrayOf(2, 3, 3, 4, 5, 6, 6, 7, 7, 6, 5, 5, 4, 3, 3, 4, 5, 7, 8, 9, 9, 8, 7, 6, 5, 4, 4, 3, 2, 2)

private fun hills() = List(10) { y -> HILL_LINE.joinToString("") { if (10 - y <= it) "x" else "." } }

/**
 * What stands on the stage of the widget "Pet & boss" (ui/theme/StageScene.kt), copied from the server's
 * app/static/sprites.js (server v0.14, "st_…" there). When one changes there, copy it here too.
 */
val STAGE_SPRITES: Map<String, List<String>> = mapOf(
    "sun" to listOf("...oo...", ".oyyyyo.", ".yyyyyy.", "oyywyyyo", "oyyyyyyo", ".yyyyyy.", ".oyyyyo.", "...oo..."),
    "cloud" to listOf("...aaa....", "..awwaaa..", ".awwaaaaa.", "aaaaaaaaaa", ".AAAAAAAA."),
    "flag" to listOf("ayyyy.", "ayyyyy", "ayNyyy", "ayyyy.", "ay....", "a.....", "a.....", "a.....", "a....."),
    "grass" to listOf("g..g..g", ".g.gg.g", "GgGgGgG"),
    "tulip" to listOf("r.r.r", "rrrrr", ".rrr.", "..g..", "g.g.g", ".ggg."),
    "bloom" to listOf(".rr..", "ryyr.", ".rr..", ".g.g.", "..Gg.", "..G.."),
    "bud" to listOf("..r..", "..g..", ".Gg..", "..G.."),
    "sunflower" to listOf(
        ".yyyyy.", "yyNNNyy", "yNNNNNy", "yyNNNyy", ".yyyyy.", "...G...", ".GGG...", "...GGG.", "...G...",
    ),
    "bush" to listOf("...gggg...", ".gggggggg.", "ggGgggGggg", "gGgggggGgg", "GGgGgGGgGG"),
    "shroom" to listOf(".rrrr.", "rwrrwr", "rrrrrr", "..ww..", "..ww.."),
    "fir" to listOf(
        "....w....", "...gwg...", "..ggggg..", "...wgg...", "..gggww..", ".ggggggg.", "..wwgg...", ".gggggww.",
        "ggggggggg", "....N....", "....N....",
    ),
    "snowman" to listOf(
        "..AAAA..", "..AAAA..", ".AAAAAA.", "..wwww..", "..wkwk..", "..wwow..", ".rrrrrr.", "wwwwwwww", "wwwwwwww",
        ".wwwwww.",
    ),
    "rock" to listOf("..aaa...", ".aaaaA..", "aaaaaAA."),
    "tuft" to listOf("N...N..", ".N.NN..", ".NNN.N."),
    "branch" to listOf("N...N.", ".N.N..", ".NN..N", "..N.N.", "..NN..", "..N..."),
    "puddle" to listOf("..ggggg..", "gggGgggGg"),
    "shirt" to listOf("b.bb.b", "bbbbbb", ".bbbb.", ".bBbb."),
    "dust" to listOf(".aaa.", "aAaAa", ".aaA."),
    "sock" to listOf("wwrr..", "rrrr..", "rrrr..", "rrrrrw", ".rrrrw"),
    "fog" to listOf("..aaaaaa..", "aaaaaaaaaa"),
    "pennants" to listOf("NNNNNNNNNNNNNNNN", "rrr.yyy.bbb.ppp.", ".r...y...b...p.."),
    "lanterns" to listOf(
        "NNNNNNNNNNNNNNNN", "..N.......N.....", ".ooo.....rrr....", ".oyo.....ryr....", ".ooo.....rrr....",
    ),
    "sheaf" to listOf("y.y.y.y", "yyyyyyy", ".yyyyy.", ".rrrrr.", "..yyy..", ".yyyyy.", "yyyYyyy", "yY.y.Yy"),
    "pumpkin" to listOf("....G....", ".oonoono.", "ooonooono", "ooonooono", "ooonooono", ".oonoono."),
    "logs" to listOf("..NN..NN..", ".NNNNNNNN.", "nNNnNNnNNn"),
    "balloons" to listOf(".rr..yy.", "rwrrywyy", "rrrryyyy", ".rr..yy.", "..N..N..", "..N.N...", "...N...."),
    "burst" to listOf(
        "....y....", ".y..y..y.", "..y...y..", "....y....", "yy.y.y.yy", "....y....", "..y...y..", ".y..y..y.",
        "....y....",
    ),
    "cake" to listOf(
        ".....yo.....", ".....ww.....", ".....rr.....", "..kkkkkkkk..", ".kwwwwwwwwk.", ".kwwpwwwpwk.",
        ".knwnnwnnnk.", ".knnnnnnnnk.", ".kppppppppk.", ".knnnnnnnnk.", "kwwwwwwwwwwk", ".kkkkkkkkkk.",
    ),
    "fire" to listOf("...r...", "..rr...", "..ror.r", ".rooorr", "roooyor", "royyyor", ".rrrrr."),
    "hills" to hills(),
)
