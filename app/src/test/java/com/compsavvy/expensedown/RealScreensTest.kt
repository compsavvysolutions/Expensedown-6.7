package com.compsavvy.expensedown

import com.compsavvy.expensedown.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

/**
 * The four UPI "History" screenshots supplied for testing, reproduced line by line (positions measured on the real
 * images). Some amounts carry the typical OCR misreads of the rupee sign (₹145 -> "7145", ₹220 -> "~220"...).
 * Reference time = when the screenshots were taken (25 Nov 2026, 01:41), so "1 day ago" must become 24 Nov.
 */
class RealScreensTest {
    private val ref = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 25, 1, 41, 0) }.timeInMillis
    private fun l(t: String, a: Int, b: Int, c: Int, d: Int) = OcrLine(t, a.toFloat(), b.toFloat(), c.toFloat(), d.toFloat())
    private data class Exp(val name: String, val amount: Double, val day: Int, val income: Boolean)

    private fun check(lines: List<OcrLine>, expected: List<Exp>, failed: Int) {
        val r = ScreenshotParser.parse(lines, 610, 1356, ref)
        assertEquals("failed payments skipped", failed, r.failedSkipped)
        assertEquals("entries", expected.size, r.entries.size)
        expected.forEachIndexed { i, e ->
            val got = r.entries[i]
            assertEquals("name #$i", e.name, got.merchant)
            assertEquals("amount #$i (${e.name})", e.amount, got.amount!!, 0.001)
            assertEquals("income #$i", e.income, got.income)
            val c = Calendar.getInstance().apply { timeInMillis = got.dateMillis }
            assertEquals("day #$i", e.day, c.get(Calendar.DAY_OF_MONTH))
            assertEquals("month #$i", Calendar.NOVEMBER, c.get(Calendar.MONTH))
        }
    }

    @Test fun screenshot1() = check(listOf(
        l("History", 24, 94, 102, 116),
        l("Paid to", 114, 287, 166, 300),
        l("NANDINI SUPER MART", 114, 312, 330, 329),
        l("₹39", 536, 312, 575, 329),
        l("18 Nov", 114, 351, 168, 363),
        l("Debited from", 448, 350, 546, 363),
        l("Paid to", 114, 441, 166, 454),
        l("Burger King", 114, 466, 246, 483),
        l("751.46", 504, 466, 575, 483),
        l("18 Nov", 114, 505, 168, 517),
        l("Debited from", 448, 504, 546, 517),
        l("Paid to", 114, 596, 166, 609),
        l("Burger King", 114, 621, 246, 638),
        l("₹222.56", 491, 621, 575, 638),
        l("18 Nov", 114, 660, 168, 672),
        l("Debited from", 448, 659, 546, 672),
        l("Paid to", 114, 750, 166, 763),
        l("HP Highway Services", 114, 775, 342, 792),
        l("₹861", 523, 775, 575, 792),
        l("18 Nov", 114, 814, 168, 826),
        l("Debited from", 448, 813, 546, 826),
        l("Payment to", 114, 905, 200, 918),
        l("Hostinger", 114, 930, 222, 947),
        l("₹899", 523, 930, 575, 947),
        l("18 Nov", 114, 969, 168, 981),
        l("Debited from", 448, 968, 546, 981),
        l("Paid to", 114, 1059, 166, 1072),
        l("Paras medical", 114, 1084, 270, 1101),
        l("2135", 523, 1084, 575, 1101),
        l("17 Nov", 114, 1123, 168, 1135),
        l("Debited from", 448, 1122, 546, 1135),
        l("Home", 39, 1251, 84, 1264),
        l("Search", 156, 1251, 209, 1264),
        l("History", 520, 1251, 578, 1267)
    ), listOf(
        Exp("NANDINI SUPER MART", 39.0, 18, false),
        Exp("Burger King", 51.46, 18, false),
        Exp("Burger King", 222.56, 18, false),
        Exp("HP Highway Services", 861.0, 18, false),
        Exp("Hostinger", 899.0, 18, false),
        Exp("Paras medical", 135.0, 17, false)
    ), 0)

    @Test fun screenshot2_skipsFailedRupeshPayment() = check(listOf(
        l("History", 24, 94, 102, 116),
        l("Paid to", 114, 318, 166, 331),
        l("SADGURU DAIRY", 114, 343, 270, 360),
        l("7145", 523, 343, 575, 360),
        l("20 Nov", 114, 382, 168, 394),
        l("Debited from", 448, 381, 546, 394),
        l("Paid to", 114, 473, 166, 486),
        l("NANDINI SUPER MART", 114, 498, 330, 515),
        l("₹45", 536, 498, 575, 515),
        l("20 Nov", 114, 537, 168, 549),
        l("Debited from", 448, 536, 546, 549),
        l("Paid to", 114, 627, 166, 640),
        l("JASLOK SWEET DRYFRUIT AND N...", 114, 652, 474, 669),
        l("₹39", 536, 652, 575, 669),
        l("20 Nov", 114, 691, 168, 703),
        l("Debited from", 448, 690, 546, 703),
        l("Paid to", 114, 782, 166, 795),
        l("Monika Vijay Argade", 114, 807, 342, 824),
        l("~220", 523, 807, 575, 824),
        l("20 Nov", 114, 846, 168, 858),
        l("Debited from", 448, 845, 546, 858),
        l("Paid to", 114, 936, 166, 949),
        l("Rupesh super market", 114, 961, 342, 978),
        l("₹100", 523, 961, 575, 978),
        l("20 Nov", 114, 1000, 168, 1012),
        l("Debited from", 448, 999, 546, 1012),
        l("Payment to", 114, 1091, 200, 1104),
        l("Rupesh super market", 114, 1116, 342, 1133),
        l("₹100", 523, 1116, 575, 1133),
        l("20 Nov", 114, 1155, 168, 1167),
        l("Failed", 503, 1154, 546, 1167),
        l("Home", 39, 1251, 84, 1264),
        l("Search", 156, 1251, 209, 1264),
        l("History", 520, 1251, 578, 1267)
    ), listOf(
        Exp("SADGURU DAIRY", 145.0, 20, false),
        Exp("NANDINI SUPER MART", 45.0, 20, false),
        Exp("JASLOK SWEET DRYFRUIT AND N...", 39.0, 20, false),
        Exp("Monika Vijay Argade", 220.0, 20, false),
        Exp("Rupesh super market", 100.0, 20, false)
    ), 1)

    @Test fun screenshot3_receivedMoneyIsIncome() = check(listOf(
        l("History", 24, 94, 102, 116),
        l("Paid to", 114, 305, 166, 318),
        l("NANDINI SUPER MART", 114, 330, 330, 347),
        l("₹77", 536, 330, 575, 347),
        l("1 day ago", 114, 369, 168, 381),
        l("Debited from", 448, 368, 546, 381),
        l("Paid to", 114, 459, 166, 472),
        l("VIVEK SHIVAJI KALEKAR", 114, 484, 366, 501),
        l("2150", 523, 484, 575, 501),
        l("1 day ago", 114, 523, 168, 535),
        l("Debited from", 448, 522, 546, 535),
        l("Received from", 114, 614, 200, 627),
        l("SARANG VILASRAO BHALERAO", 114, 639, 402, 656),
        l("+ ₹7,400", 504, 639, 575, 656),
        l("23 Nov", 114, 678, 168, 690),
        l("Credited to", 448, 677, 546, 690),
        l("Paid to", 114, 768, 166, 781),
        l("JAYDEEP ASHOK DHANURE", 114, 793, 366, 810),
        l("₹871.2", 504, 793, 575, 810),
        l("23 Nov", 114, 832, 168, 844),
        l("Debited from", 448, 831, 546, 844),
        l("Paid to", 114, 923, 166, 936),
        l("Pema Ram", 114, 948, 210, 965),
        l("₹30", 536, 948, 575, 965),
        l("21 Nov", 114, 987, 168, 999),
        l("Debited from", 448, 986, 546, 999),
        l("Paid to", 114, 1077, 166, 1090),
        l("METRO SALES CORPORATION", 114, 1102, 390, 1119),
        l("₹10", 536, 1102, 575, 1119),
        l("20 Nov", 114, 1141, 168, 1153),
        l("Debited from", 448, 1140, 546, 1153),
        l("Home", 39, 1251, 84, 1264),
        l("Search", 156, 1251, 209, 1264),
        l("History", 520, 1251, 578, 1267)
    ), listOf(
        Exp("NANDINI SUPER MART", 77.0, 24, false),
        Exp("VIVEK SHIVAJI KALEKAR", 150.0, 24, false),
        Exp("SARANG VILASRAO BHALERAO", 7400.0, 23, true),
        Exp("JAYDEEP ASHOK DHANURE", 871.2, 23, false),
        Exp("Pema Ram", 30.0, 21, false),
        Exp("METRO SALES CORPORATION", 10.0, 20, false)
    ), 0)

    @Test fun screenshot4_skipsFailedNaajPayment() = check(listOf(
        l("History", 24, 94, 102, 116),
        l("Paid to", 114, 287, 166, 300),
        l("Naaj.CA Compsavvy", 114, 312, 318, 329),
        l("7304", 523, 312, 575, 329),
        l("20 Nov", 114, 351, 168, 363),
        l("Debited from", 448, 350, 546, 363),
        l("Paid to", 114, 442, 166, 455),
        l("SHAGUPTA NASAREEN", 114, 467, 318, 484),
        l("₹500", 523, 467, 575, 484),
        l("20 Nov", 114, 506, 168, 518),
        l("Debited from", 448, 505, 546, 518),
        l("Paid to", 114, 596, 166, 609),
        l("Aai Mata supermarkets", 114, 621, 366, 638),
        l("340", 536, 621, 575, 638),
        l("20 Nov", 114, 660, 168, 672),
        l("Debited from", 448, 659, 546, 672),
        l("Paid to", 114, 751, 166, 764),
        l("Naaj.CA Compsavvy", 114, 776, 318, 793),
        l("₹306", 523, 776, 575, 793),
        l("19 Nov", 114, 815, 168, 827),
        l("Debited from", 448, 814, 546, 827),
        l("Payment to", 114, 905, 200, 918),
        l("Naaj.CA Compsavvy", 114, 930, 318, 947),
        l("₹306", 523, 930, 575, 947),
        l("19 Nov", 114, 969, 168, 981),
        l("Failed", 503, 968, 546, 981),
        l("Paid to", 114, 1060, 166, 1073),
        l("NANDINI SUPER MART", 114, 1085, 330, 1102),
        l("₹39", 536, 1085, 575, 1102),
        l("18 Nov", 114, 1124, 168, 1136),
        l("Debited from", 448, 1123, 546, 1136),
        l("Home", 39, 1251, 84, 1264),
        l("Search", 156, 1251, 209, 1264),
        l("History", 520, 1251, 578, 1267)
    ), listOf(
        Exp("Naaj.CA Compsavvy", 304.0, 20, false),
        Exp("SHAGUPTA NASAREEN", 500.0, 20, false),
        Exp("Aai Mata supermarkets", 40.0, 20, false),
        Exp("Naaj.CA Compsavvy", 306.0, 19, false),
        Exp("NANDINI SUPER MART", 39.0, 18, false)
    ), 1)

    @Test fun zoomedAmountReadRepairsRupeeSign() {
        // the amount column re-read on its own: ₹ misread as a digit, or read correctly
        assertEquals(135.0, ScreenshotParser.amountFromCrop(listOf(OcrLine("2135", 0f, 0f, 52f, 17f)))!!.first!!, 0.001)
        assertEquals(39.0, ScreenshotParser.amountFromCrop(listOf(OcrLine("₹39", 0f, 0f, 39f, 17f)))!!.first!!, 0.001)
        assertEquals(871.2, ScreenshotParser.amountFromCrop(listOf(OcrLine("₹871.2", 0f, 0f, 73f, 17f)))!!.first!!, 0.001)
        assertNull(ScreenshotParser.amountFromCrop(listOf(OcrLine("Debited from", 0f, 40f, 100f, 52f))))
    }
}
