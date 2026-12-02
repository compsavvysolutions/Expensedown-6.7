package com.compsavvy.expensedown.core

/**
 * Turns spoken number words into digits, so "तीनशे रुपये", "तीन सौ रुपये" or "three hundred rupees" become 300.
 * Covers English, Hindi and Marathi (all languages that return digits already work without this).
 * Text that already contains digits is left untouched.
 */
object NumberWords {
    private val words = HashMap<String, Pair<Boolean, Long>>()   // word -> (isMultiplier, value)

    private fun norm(s: String): String =
        s.lowercase().replace("\u093C", "").replace("\u200C", "").replace("\u200D", "").replace('\u0901', '\u0902')

    private fun add(v: Long, vararg ws: String) { for (w in ws) words[norm(w)] = false to v }
    private fun mul(v: Long, vararg ws: String) { for (w in ws) words[norm(w)] = true to v }

    private val EN_SMALL = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val EN_TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val HI = listOf("शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ", "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस", "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस", "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस", "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चौवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास", "पचास", "इक्यावन", "बावन", "तिरपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ", "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर", "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उनासी", "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी", "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पंचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे")
    private val MR = listOf("शून्य", "एक", "दोन", "तीन", "चार", "पाच", "सहा", "सात", "आठ", "नऊ", "दहा", "अकरा", "बारा", "तेरा", "चौदा", "पंधरा", "सोळा", "सतरा", "अठरा", "एकोणीस", "वीस", "एकवीस", "बावीस", "तेवीस", "चोवीस", "पंचवीस", "सव्वीस", "सत्तावीस", "अठ्ठावीस", "एकोणतीस", "तीस", "एकतीस", "बत्तीस", "तेहतीस", "चौतीस", "पस्तीस", "छत्तीस", "सदतीस", "अडतीस", "एकोणचाळीस", "चाळीस", "एक्केचाळीस", "बेचाळीस", "त्रेचाळीस", "चव्वेचाळीस", "पंचेचाळीस", "सेहेचाळीस", "सत्तेचाळीस", "अठ्ठेचाळीस", "एकोणपन्नास", "पन्नास", "एक्कावन्न", "बावन्न", "त्रेपन्न", "चौपन्न", "पंचावन्न", "छप्पन्न", "सत्तावन्न", "अठ्ठावन्न", "एकोणसाठ", "साठ", "एकसष्ट", "बासष्ट", "त्रेसष्ट", "चौसष्ट", "पासष्ट", "सहासष्ट", "सदुसष्ट", "अडुसष्ट", "एकोणसत्तर", "सत्तर", "एकाहत्तर", "बाहत्तर", "त्र्याहत्तर", "चौऱ्याहत्तर", "पंच्याहत्तर", "शहात्तर", "सत्त्याहत्तर", "अठ्ठ्याहत्तर", "एकोणऐंशी", "ऐंशी", "एक्क्याऐंशी", "ब्याऐंशी", "त्र्याऐंशी", "चौऱ्याऐंशी", "पंच्याऐंशी", "शहाऐंशी", "सत्त्याऐंशी", "अठ्ठ्याऐंशी", "एकोणनव्वद", "नव्वद", "एक्क्याण्णव", "ब्याण्णव", "त्र्याण्णव", "चौऱ्याण्णव", "पंच्याण्णव", "शहाण्णव", "सत्त्याण्णव", "अठ्ठ्याण्णव", "नव्व्याण्णव")

    init {
        EN_SMALL.forEachIndexed { i, w -> add(i.toLong(), w) }
        EN_TENS.forEachIndexed { i, w -> add((i + 2) * 10L, w) }
        HI.forEachIndexed { i, w -> add(i.toLong(), w) }
        MR.forEachIndexed { i, w -> add(i.toLong(), w) }
        add(5, "पांच"); add(6, "छः", "छे", "छ"); add(15, "पन्द्रह"); add(28, "अठाईस"); add(33, "तेंतीस"); add(53, "तिरेपन")
        add(44, "चवालीस"); add(31, "इकत्तीस"); add(2, "दोन"); add(33, "तेहेतीस")
        // Marathi "hundreds" are one word: तीनशे = 300
        add(100, "शंभर"); add(200, "दोनशे"); add(300, "तीनशे"); add(400, "चारशे"); add(500, "पाचशे")
        add(600, "सहाशे"); add(700, "सातशे"); add(800, "आठशे"); add(900, "नऊशे")
        add(150, "दीडशे"); add(250, "अडीचशे")
        mul(100, "hundred", "सौ", "शे")
        mul(1000, "thousand", "हजार", "हज़ार")
        mul(100000, "lakh", "lakhs", "lac", "lacs", "लाख")
        mul(10000000, "crore", "crores", "करोड", "करोड़", "कोटी")
    }

    private val CURRENCY = Regex("""(?i)(rupee|rupaye|\brs\b|\binr\b|₹|रुपय|रुपए|रुपया|\bरु\b)""")
    private val TRIM = charArrayOf(',', '.', '।', '!', '?', ';', ':', '"', '\'', '(', ')')

    private fun lookup(tok: String): Pair<Boolean, Long>? = words[norm(tok.trim(*TRIM))]

    private fun compose(run: List<Pair<Boolean, Long>>): List<Long> {
        val res = ArrayList<Long>()
        var total = 0L
        var cur = 0L
        var any = false
        fun flush() {
            if (any) res.add(total + cur)
            total = 0L; cur = 0L; any = false
        }
        for ((isMul, v) in run) {
            if (!isMul) {
                val low = cur % 100L
                val ok = low == 0L || (low % 10L == 0L && v < 10L)
                if (!ok) flush()
                cur += v
                any = true
            } else if (v == 100L) {
                cur = (if (cur == 0L) 1L else cur) * 100L
                any = true
            } else {
                total += (if (cur == 0L) 1L else cur) * v
                cur = 0L
                any = true
            }
        }
        flush()
        return res
    }

    fun normalize(text: String): String {
        if (text.any { it.isDigit() }) return text
        val src = text.replace(Regex("""(?<=\p{L})-(?=\p{L})"""), " ")
        val toks = Regex("""\S+""").findAll(src).map { it.value }.toList()
        val hasCurrency = CURRENCY.containsMatchIn(src)
        val out = ArrayList<String>()
        var i = 0
        while (i < toks.size) {
            if (lookup(toks[i]) == null) {
                out.add(toks[i]); i++; continue
            }
            val run = ArrayList<Pair<Boolean, Long>>()
            var j = i
            while (j < toks.size) {
                val t = lookup(toks[j])
                if (t != null) {
                    run.add(t); j++
                } else if (toks[j].equals("and", ignoreCase = true) && run.isNotEmpty() && j + 1 < toks.size && lookup(toks[j + 1]) != null) {
                    j++
                } else break
            }
            val nums = compose(run)
            // a lone small word such as "one coffee" is not an amount unless a currency word is present
            if (!hasCurrency && nums.all { it < 10L }) {
                for (k in i until j) out.add(toks[k])
            } else {
                nums.forEach { out.add(it.toString()) }
            }
            i = j
        }
        return out.joinToString(" ")
    }
}
