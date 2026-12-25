package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The expected pictures were worked out by the server's own account.js (identiconPattern). */
class AccountPictureTest {
    private fun check(name: String, color: PictureColor, blocks: String) = assertEquals(
        AccountPicture(color, blocks.split(" ").map { it[0].digitToInt() to it[1].digitToInt() }), accountPicture(name),
    )

    @Test
    fun theSamePictureAsInThePage() {
        check("Alex", PictureColor.RED, "00 11 02 22 03 13 33 04 34 05 15 16 26")
        check("tester", PictureColor.BLUE, "01 11 21 31 22 32 13 23 34 15 35 06 16 26 36")
        check("Robin", PictureColor.BLUE, "10 20 30 31 12 03 13 33 14 24 34 05 15 16")
        check("Jörg_7", PictureColor.GOLD, "00 10 20 30 01 21 31 02 12 22 32 03 13 24 34 05 15 26")
        check("a", PictureColor.BLUE, "30 01 11 12 32 13 23 33 34 05 35 06 16")
    }

    @Test
    fun upperAndLowerCaseMakeNoDifference() = assertEquals(accountPicture("alex"), accountPicture("ALEX"))
}
