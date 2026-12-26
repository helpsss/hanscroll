package com.example.data.dictionary

object PinyinUtils {

    private val toneMap = mapOf(
        'ā' to ('a' to 1), 'á' to ('a' to 2), 'ǎ' to ('a' to 3), 'à' to ('a' to 4),
        'ē' to ('e' to 1), 'é' to ('e' to 2), 'ě' to ('e' to 3), 'è' to ('e' to 4),
        'ī' to ('i' to 1), 'í' to ('i' to 2), 'ǐ' to ('i' to 3), 'ì' to ('i' to 4),
        'ō' to ('o' to 1), 'ó' to ('o' to 2), 'ǒ' to ('o' to 3), 'ò' to ('o' to 4),
        'ū' to ('u' to 1), 'ú' to ('u' to 2), 'ǔ' to ('u' to 3), 'ù' to ('u' to 4),
        'ǖ' to ('v' to 1), 'ǘ' to ('v' to 2), 'ǚ' to ('v' to 3), 'ǜ' to ('v' to 4),
        'ü' to ('v' to 5),
        'Ā' to ('A' to 1), 'Á' to ('A' to 2), 'Ǎ' to ('A' to 3), 'À' to ('A' to 4),
        'Ē' to ('E' to 1), 'É' to ('E' to 2), 'Ě' to ('E' to 3), 'È' to ('E' to 4),
        'Ī' to ('I' to 1), 'Í' to ('I' to 2), 'Ǐ' to ('I' to 3), 'Ì' to ('I' to 4),
        'Ō' to ('O' to 1), 'Ó' to ('O' to 2), 'Ǒ' to ('O' to 3), 'Ò' to ('O' to 4),
        'Ū' to ('U' to 1), 'Ú' to ('U' to 2), 'Ǔ' to ('U' to 3), 'Ù' to ('U' to 4)
    )

    fun stripTones(pinyin: String): String {
        val sb = StringBuilder(pinyin.length)
        for (c in pinyin) {
            val mapped = toneMap[c]
            if (mapped != null) {
                sb.append(mapped.first.lowercaseChar())
            } else if (!c.isWhitespace()) {
                sb.append(c.lowercaseChar())
            }
        }
        return sb.toString()
    }

    fun toneOfSyllable(syllable: String): Int {
        for (c in syllable) {
            val tone = toneMap[c]?.second
            if (tone != null && tone in 1..4) return tone
        }
        return 5
    }

    fun primaryTone(pinyin: String): Int {
        val first = pinyin.trim().split(' ').firstOrNull() ?: return 5
        return toneOfSyllable(first)
    }

    fun isCjkChar(c: Char): Boolean {
        val code = c.code
        return (code in 0x4E00..0x9FFF) || (code in 0x3400..0x4DBF)
    }

    fun isSentenceEnd(c: Char): Boolean {
        return c == '。' || c == '！' || c == '？' || c == '!' || c == '?' || c == '；' || c == ';'
    }

    fun countCjkChars(text: String): Int = text.count { isCjkChar(it) }

    fun estimateReadingMinutes(cjkCount: Int): Int {
        return ((cjkCount / 90f) + 0.5f).toInt().coerceAtLeast(1)
    }

    private val validSyllableBases: Set<String> = hashSetOf(
        "a","ai","an","ang","ao","ba","bai","ban","bang","bao","bei","ben","beng","bi","bian","biao","bie","bin","bing","bo","bu",
        "ca","cai","can","cang","cao","ce","cen","ceng","cha","chai","chan","chang","chao","che","chen","cheng","chi","chong","chou","chu","chua","chuai","chuan","chuang","chui","chun","chuo","ci","cong","cou","cu","cuan","cui","cun","cuo",
        "da","dai","dan","dang","dao","de","dei","den","deng","di","dia","dian","diao","die","ding","diu","dong","dou","du","duan","dui","dun","duo",
        "e","ei","en","eng","er",
        "fa","fan","fang","fei","fen","feng","fiao","fo","fou","fu",
        "ga","gai","gan","gang","gao","ge","gei","gen","geng","gong","gou","gu","gua","guai","guan","guang","gui","gun","guo",
        "ha","hai","han","hang","hao","he","hei","hen","heng","hm","hng","hong","hou","hu","hua","huai","huan","huang","hui","hun","huo",
        "ji","jia","jian","jiang","jiao","jie","jin","jing","jiong","jiu","ju","juan","jue","jun",
        "ka","kai","kan","kang","kao","ke","kei","ken","keng","kong","kou","ku","kua","kuai","kuan","kuang","kui","kun","kuo",
        "la","lai","lan","lang","lao","le","lei","leng","li","lia","lian","liang","liao","lie","lin","ling","liu","lo","long","lou","lu","luan","lue","lun","luo","lv","lve","lü","lüe",
        "m","ma","mai","man","mang","mao","me","mei","men","meng","mi","mian","miao","mie","min","ming","miu","mo","mou","mu",
        "n","na","nai","nan","nang","nao","ne","nei","nen","neng","ng","ni","nian","niang","niao","nie","nin","ning","niu","nong","nou","nu","nuan","nue","nun","nuo","nv","nve","nü","nüe",
        "o","ou",
        "pa","pai","pan","pang","pao","pei","pen","peng","pi","pian","piao","pie","pin","ping","po","pou","pu",
        "qi","qia","qian","qiang","qiao","qie","qin","qing","qiong","qiu","qu","quan","que","qun",
        "ran","rang","rao","re","ren","reng","ri","rong","rou","ru","rua","ruan","rui","run","ruo",
        "sa","sai","san","sang","sao","se","sen","seng","sha","shai","shan","shang","shao","she","shei","shen","sheng","shi","shou","shu","shua","shuai","shuan","shuang","shui","shun","shuo","si","song","sou","su","suan","sui","sun","suo",
        "ta","tai","tan","tang","tao","te","tei","teng","ti","tian","tiao","tie","ting","tong","tou","tu","tuan","tui","tun","tuo",
        "wa","wai","wan","wang","wei","wen","weng","wo","wu",
        "xi","xia","xian","xiang","xiao","xie","xin","xing","xiong","xiu","xu","xuan","xue","xun",
        "ya","yan","yang","yao","ye","yi","yin","ying","yo","yong","you","yu","yuan","yue","yun",
        "za","zai","zan","zang","zao","ze","zei","zen","zeng","zha","zhai","zhan","zhang","zhao","zhe","zhei","zhen","zheng","zhi","zhong","zhou","zhu","zhua","zhuai","zhuan","zhuang","zhui","zhun","zhuo","zi","zong","zou","zu","zuan","zui","zun","zuo"
    )

    private fun countToneMarks(s: String): Int {
        var count = 0
        for (c in s) {
            val t = toneMap[c]?.second
            if (t != null && t in 1..4) count++
        }
        return count
    }

    private fun isValidPinyinSyllable(token: String): Boolean {
        if (token.isEmpty() || token.length > 7) return false
        if (countToneMarks(token) > 1) return false
        val plain = stripTonesPreserveUmlaut(token)
        if (plain in validSyllableBases) return true
        if (plain.length >= 2 && plain.endsWith('r') && plain.dropLast(1) in validSyllableBases) return true
        return false
    }

    private fun stripTonesPreserveUmlaut(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            val mapped = toneMap[c]
            if (mapped != null) {
                sb.append(if (mapped.first == 'v') 'ü' else mapped.first.lowercaseChar())
            } else {
                sb.append(c.lowercaseChar())
            }
        }
        return sb.toString()
    }

    /**
     * Splits a pinyin string into individual syllable tokens.
     * Fast-paths already space-separated pinyin; safely segments unspaced pinyin (e.g. "tiānhuābǎn")
     * or apostrophe/hyphen-joined compounds ("píng’ān", "yìsī-bùgǒu") so tone coloring never merges syllables.
     */
    fun splitSyllables(pinyin: String): List<String> {
        val trimmed = pinyin.trim()
        if (trimmed.isEmpty()) return emptyList()

        val result = ArrayList<String>(4)
        var i = 0
        val n = trimmed.length
        while (i < n) {
            while (i < n && (trimmed[i].isWhitespace() || trimmed[i] == '-' || trimmed[i] == '–' || trimmed[i] == '—')) i++
            val start = i
            while (i < n && !trimmed[i].isWhitespace() && trimmed[i] != '-' && trimmed[i] != '–' && trimmed[i] != '—') i++
            if (i > start) {
                val raw = trimmed.substring(start, i)
                val core = raw.trimEnd('.', ',', '!', '?', ';', ':', ')', '）')
                if (core.isEmpty() || isValidPinyinSyllable(core)) {
                    result.add(raw)
                } else {
                    val tailPunct = raw.substring(core.length)
                    val parts = splitUnspacedWord(core)
                    if (parts.isNotEmpty()) {
                        for (idx in parts.indices) {
                            result.add(if (idx == parts.lastIndex) parts[idx] + tailPunct else parts[idx])
                        }
                    } else {
                        result.add(raw)
                    }
                }
            }
        }
        return result
    }

    private fun splitUnspacedWord(word: String): List<String> {
        val normalized = word.replace('’', '\'').replace('‘', '\'')
        if ('\'' in normalized) {
            val out = ArrayList<String>(4)
            for (piece in normalized.split('\'')) {
                if (piece.isNotEmpty()) out.addAll(splitUnspacedWord(piece))
            }
            return out
        }
        val n = normalized.length
        if (n == 0 || n > 48) return listOf(word)

        // Shortest-count DP with preference for tone-marked, longer valid Mandarin syllables
        val bestCount = IntArray(n + 1) { Int.MAX_VALUE }
        val bestScore = IntArray(n + 1) { Int.MIN_VALUE }
        val nextJump = IntArray(n + 1) { -1 }
        bestCount[n] = 0
        bestScore[n] = 0

        for (i in n - 1 downTo 0) {
            val maxEnd = minOf(n, i + 7)
            for (j in i + 1..maxEnd) {
                if (bestCount[j] == Int.MAX_VALUE) continue
                val sub = normalized.substring(i, j)
                if (isValidPinyinSyllable(sub)) {
                    val plain = stripTonesPreserveUmlaut(sub)
                    val isErhua = plain !in validSyllableBases && plain.endsWith('r')
                    val score = bestScore[j] + (j - i) * 2 - (if (isErhua) 3 else 0) + (if (countToneMarks(sub) == 1) 4 else 0)
                    val count = bestCount[j] + 1
                    if (count < bestCount[i] || (count == bestCount[i] && score > bestScore[i])) {
                        bestCount[i] = count
                        bestScore[i] = score
                        nextJump[i] = j
                    }
                }
            }
        }

        if (nextJump[0] == -1) return listOf(word)
        val tokens = ArrayList<String>(bestCount[0])
        var pos = 0
        while (pos < n && nextJump[pos] > pos) {
            tokens.add(normalized.substring(pos, nextJump[pos]))
            pos = nextJump[pos]
        }
        return if (pos == n) tokens else listOf(word)
    }

    fun splitParagraphs(text: String): List<String> {
        return text
            .replace("\r\n", "\n")
            .split(Regex("\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (c in text) {
            current.append(c)
            if (isSentenceEnd(c) || c == '\n') {
                val sentence = current.toString().trim()
                if (sentence.isNotEmpty()) {
                    result.add(sentence)
                }
                current.clear()
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(tail)
        return result
    }
}
