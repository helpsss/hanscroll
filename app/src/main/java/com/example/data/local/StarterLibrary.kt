package com.example.data.local

import com.example.data.dictionary.PinyinUtils

object StarterLibrary {

    fun starterArticles(): List<ArticleEntity> {
        val now = System.currentTimeMillis()
        val raw = listOf(
            ArticleSeed(
                title = "山间茶屋",
                englishTitle = "The Mountain Teahouse",
                author = "林清",
                category = "Story",
                hskLevel = 2,
                coverKey = "tea",
                lastReadAt = now - 1000L * 60 * 15,
                progress = 0.28f,
                paragraphIdx = 1,
                isBookmarked = true,
                body = """
                    每天早上，山间的雾气慢慢散开。在一条安静的小路旁边，有一座小小的木头茶屋。茶屋的门口种着很多绿色的竹子，风吹过的时候，竹叶轻轻响起。

                    茶屋的老板是一位老人。他总是很早起床，打开木窗，泡一壶热茶。阳光从窗外照进来，洒在旧旧的木桌上，空气里散发着淡淡的茶香。

                    今天早上，一位年轻的旅人走近茶屋。他走了很远的路，觉得有点累。他推开木门，找了一个窗边的位置坐下，轻声说：“老板，请给我一杯热茶。”

                    老人笑着点头，倒满一杯绿茶，递给旅人。旅人端起茶杯，慢慢喝了一口。茶水很暖，味道清淡，让人觉得特别舒服。

                    窗外是一座安静的山，远处有几只鸟飞过天空。旅人打开随身带着的笔记本，写下了今天的心情：有时候，最美好的休息，就是喝一杯热茶，看看山间的云。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "古镇灯火",
                englishTitle = "Lanterns of the Old Canal Town",
                author = "周晚",
                category = "Folktale",
                hskLevel = 3,
                coverKey = "lantern",
                lastReadAt = now - 1000L * 60 * 180,
                progress = 0.0f,
                paragraphIdx = 0,
                isBookmarked = false,
                body = """
                    黄昏的时候，古镇变得格外宁静。太阳慢慢落下，暮色笼罩了石桥和古老的屋檐。河边的人家开始一盏一盏点亮红色的灯笼。

                    河水静静流淌，温暖的灯光倒映在水面上，像一条流动的星河。一条小船从石桥下面缓缓穿过，水面上散开了一圈一圈温柔的波纹。

                    老掌柜站在茶馆的门口，望着河面微笑。他记得自己小时候，每当黄昏来临，孩子们都会沿着石板路跑来跑去，看着灯火照亮整条街。

                    多年以后，虽然城市越来越热闹，但是这座古镇依旧保持着从前的习惯。每到晚上，无论谁经过石桥，都能看见那一片柔软的红光。

                    一位远方的过客停下脚步，抬头看着灯笼，轻声感叹：原来有些记忆，一直像河边的灯火一样，安静地等待着归人。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "秋天的笔记",
                englishTitle = "Notes from an Autumn Desk",
                author = "苏然",
                category = "Essay",
                hskLevel = 4,
                coverKey = "scholar",
                lastReadAt = now - 1000L * 60 * 60 * 24,
                progress = 0.0f,
                paragraphIdx = 0,
                isBookmarked = true,
                body = """
                    秋天是我最喜欢的季节。早晨的空气微凉，风吹过街角的银杏树，金黄的落叶一片一片飘落下来，像给大地盖上了一层薄薄的纸。

                    我习惯在午后整理书桌。翻开那本泛黄的笔记本，桌旁放着一支毛笔和一杯热茶。虽然现在大家常常使用手机记录生活，但是用笔在纸上写下文字，依然有一种特别的安心感。

                    每一次学习新的汉字，都像打开一扇小小的窗户。刚开始也许觉得陌生，读起来并不容易。只要保持耐心，每天读几页故事，记住几个有用的词语，进步就会在不知不觉中出现。

                    我们不必急着读完所有的书。阅读本来就是一场悠闲的旅行，沿着喜欢的句子慢慢前行，偶尔停下来欣赏窗外的阳光，就已经足够美好。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "云端星河",
                englishTitle = "Sea of Stars Above the Clouds",
                author = "顾言",
                category = "Fantasy",
                hskLevel = 5,
                coverKey = "starlight",
                lastReadAt = now - 1000L * 60 * 60 * 48,
                progress = 0.0f,
                paragraphIdx = 0,
                isBookmarked = false,
                body = """
                    传说在最高的山峰之上，有一片永远不会消失的云海。每当夜色降临，弯月升起，无数金色的星星便会闪烁在靛蓝色的天空之中。

                    年轻的少年背着长剑，沿着古老的山路缓缓向上行走。微风掠过松林，雾气在他脚下散开，仿佛整个世界都在此刻陷入了寂静。

                    山顶的凉亭里，师父已经守候了很久。他没有回头，只是静静凝视着远方的星河，轻声说道：“你终于来了。这片云海看似平静，却藏着无数古老的秘密。”

                    少年走近石桌，看见上面刻着淡淡的符文，在月光下散发着微弱的银光。那一刻，他突然明白，真正的力量从来不是匆忙追求而来，而是在漫长的等待与坚持中慢慢苏醒。

                    星光洒在两人的身上，山风吹起少年的衣角，属于他的远方旅程，才刚刚开始。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "早晨的咖啡店",
                englishTitle = "The Morning Coffee Shop",
                author = "安然",
                category = "Story",
                hskLevel = 1,
                coverKey = "tea",
                lastReadAt = now - 1000L * 60 * 60 * 72,
                progress = 0.65f,
                paragraphIdx = 2,
                isBookmarked = false,
                body = """
                    今天天气很好，太阳出来了。早上八点，我去家旁边的咖啡店。

                    店里很干净，也很安静。我喜欢坐在窗户旁边，看外面的人走路。

                    我点了一杯热咖啡和一块面包。咖啡很香，面包很好吃。

                    我的朋友也来了。我们一边喝咖啡，一边说话，觉得非常高兴。

                    明天早上，我们还要一起再来这里看书。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "深夜书局",
                englishTitle = "The Midnight Bookshop",
                author = "陆川",
                category = "Story",
                hskLevel = 6,
                coverKey = "lantern",
                lastReadAt = now - 1000L * 60 * 60 * 96,
                progress = 0.0f,
                paragraphIdx = 0,
                isBookmarked = false,
                body = """
                    城市深夜的细雨总让人脚步放慢。拐过一条寂静的小巷，木门上方挂着一盏微弱的灯笼，门牌上写着三个旧字：深夜书局。

                    推开门时，门上的铜铃发出一声清脆的响动。屋里弥漫着淡淡的墨香与旧书页特有的气息，高高的书架几乎碰到了天花板。

                    柜台后面，老板正借着柔和的灯光翻阅一本书。他抬头微笑，并不急着询问客人需要什么，仿佛每一位深夜走进来的读者，都只是来避一场短暂的雨。

                    我在角落找到一本泛黄的散文集，书页之间竟然夹着一片褪色的银杏叶，叶柄旁用毛笔写着一行小字：愿你在陌生的城市，依然保有阅读的宁静。

                    合上书时，窗外的雨声已经渐渐停止。原来有些陌生人的善意，会跨越岁月，在最安静的夜晚轻轻唤醒你心底的温暖。
                """.trimIndent()
            )
        )

        return raw.mapIndexed { idx, seed ->
            val chars = PinyinUtils.countCjkChars(seed.body)
            ArticleEntity(
                title = seed.title,
                englishTitle = seed.englishTitle,
                author = seed.author,
                category = seed.category,
                hskLevel = seed.hskLevel,
                coverKey = seed.coverKey,
                body = seed.body,
                characterCount = chars,
                estimatedMinutes = PinyinUtils.estimateReadingMinutes(chars),
                scrollProgress = seed.progress,
                currentParagraphIndex = seed.paragraphIdx,
                isBookmarked = seed.isBookmarked,
                isImported = false,
                lastReadAt = seed.lastReadAt,
                createdAt = now - idx * 1000L
            )
        }
    }

    fun starterSavedWords(): List<SavedWordEntity> {
        val now = System.currentTimeMillis()
        return listOf(
            SavedWordEntity(
                hanzi = "竹叶",
                pinyin = "zhú yè",
                pinyinPlain = "zhuye",
                definition = "bamboo leaf",
                hskLevel = 4,
                contextSentence = "风吹过的时候，竹叶轻轻响起。",
                sourceArticleTitle = "山间茶屋",
                status = WordStatus.LEARNING,
                nextReviewAt = now - 60_000L,
                savedAt = now - 1000L * 60 * 40
            ),
            SavedWordEntity(
                hanzi = "散发",
                pinyin = "sàn fā",
                pinyinPlain = "sanfa",
                definition = "to emit; give off (a scent or light)",
                hskLevel = 5,
                contextSentence = "空气里散发着淡淡的茶香。",
                sourceArticleTitle = "山间茶屋",
                status = WordStatus.LEARNING,
                nextReviewAt = now - 60_000L,
                savedAt = now - 1000L * 60 * 35
            ),
            SavedWordEntity(
                hanzi = "旅人",
                pinyin = "lǚ rén",
                pinyinPlain = "lvren",
                definition = "traveler; wayfarer",
                hskLevel = 5,
                contextSentence = "今天早上，一位年轻的旅人走近茶屋。",
                sourceArticleTitle = "山间茶屋",
                status = WordStatus.REVIEWING,
                repetitions = 1,
                intervalDays = 1,
                nextReviewAt = now - 30_000L,
                savedAt = now - 1000L * 60 * 30
            ),
            SavedWordEntity(
                hanzi = "黄昏",
                pinyin = "huáng hūn",
                pinyinPlain = "huanghun",
                definition = "dusk; twilight",
                hskLevel = 5,
                contextSentence = "黄昏的时候，古镇变得格外宁静。",
                sourceArticleTitle = "古镇灯火",
                status = WordStatus.LEARNING,
                nextReviewAt = now - 10_000L,
                savedAt = now - 1000L * 60 * 20
            ),
            SavedWordEntity(
                hanzi = "宁静",
                pinyin = "níng jìng",
                pinyinPlain = "ningjing",
                definition = "tranquil; serene; peaceful",
                hskLevel = 5,
                contextSentence = "黄昏的时候，古镇变得格外宁静。",
                sourceArticleTitle = "古镇灯火",
                status = WordStatus.MASTERED,
                repetitions = 3,
                intervalDays = 14,
                easeFactor = 2.6f,
                nextReviewAt = now + 1000L * 60 * 60 * 24 * 10,
                savedAt = now - 1000L * 60 * 60 * 48
            )
        )
    }

    private data class ArticleSeed(
        val title: String,
        val englishTitle: String,
        val author: String,
        val category: String,
        val hskLevel: Int,
        val coverKey: String,
        val lastReadAt: Long,
        val progress: Float,
        val paragraphIdx: Int,
        val isBookmarked: Boolean,
        val body: String
    )
}
