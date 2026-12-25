package com.example.data.local

import com.example.data.dictionary.PinyinUtils

object StarterLibrary {

    fun starterArticles(): List<ArticleEntity> {
        val now = System.currentTimeMillis()
        val raw = listOf(
            // HSK 1
            ArticleSeed(
                title = "早晨的咖啡店",
                englishTitle = "The Morning Coffee Shop",
                author = "安然",
                category = "Graded Reader",
                hskLevel = 1,
                coverKey = "coffee",
                body = """
                    今天天气很好，太阳出来了。早上八点，我去家旁边的咖啡店。

                    店里很干净，也很安静。我喜欢坐在窗户旁边，看外面的人走路。

                    我点了一杯热咖啡和一块面包。咖啡很香，面包很好吃。

                    我的朋友也来了。我们一边喝咖啡，一边说话，觉得非常高兴。

                    明天早上，我们还要一起再来这里看书。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "守株待兔",
                englishTitle = "Waiting by the Tree Stump",
                author = "韩非子 · 改编",
                category = "Classic Fable",
                hskLevel = 1,
                coverKey = "rabbit",
                body = """
                    从前，有一个农民，他每天都在田里干活。田边有一棵老树。

                    有一天上午，一只小白兔从草里跑出来。它跑得太快了，不小心撞在树上，晕倒了。

                    农民跑过去，高兴地把白兔带回家，做了一顿很好吃的晚饭。

                    他想：“每天干活太累了。如果我每天坐在这里等，一定还会有白兔自己跑过来。”

                    从那天以后，他再也不去田里干活了，每天只坐在树旁边等。很多天过去了，一只白兔也没有来，他的田里却长满了草。
                """.trimIndent()
            ),

            // HSK 2
            ArticleSeed(
                title = "山间茶屋",
                englishTitle = "The Mountain Teahouse",
                author = "林清",
                category = "Graded Reader",
                hskLevel = 2,
                coverKey = "tea",
                body = """
                    每天早上，山间的雾气慢慢散开。在一条安静的小路旁边，有一座小小的木头茶屋。茶屋的门口种着很多绿色的竹子，风吹过的时候，竹叶轻轻响起。

                    茶屋的老板是一位老人。他总是很早起床，打开木窗，泡一壶热茶。阳光从窗外照进来，洒在旧旧的木桌上，空气里散发着淡淡的茶香。

                    今天早上，一位年轻的旅人走近茶屋。他走了很远的路，觉得有点累。他推开木门，找了一个窗边的位置坐下，轻声说：“老板，请给我一杯热茶。”

                    老人笑着点头，倒满一杯绿茶，递给旅人。旅人端起茶杯，慢慢喝了一口。茶水很暖，味道清淡，让人觉得特别舒服。

                    窗外是一座安静的山，远处有几只鸟飞过天空。旅人打开随身带着的笔记本，写下了今天的心情：有时候，最美好的休息，就是喝一杯热茶，看看山间的云。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "狐假虎威",
                englishTitle = "The Fox Borrowing the Tiger's Might",
                author = "战国策 · 改编",
                category = "Classic Fable",
                hskLevel = 2,
                coverKey = "fox",
                body = """
                    森林里有一只大老虎，它每天都在找东西吃。有一天，老虎抓住了一只小狐狸。

                    狐狸非常害怕，但是它很聪明。它抬起头，大声对老虎说：“你不能吃我！老天让我做森林里的百兽之王，如果你吃了我，大家都会生气的。”

                    老虎半信半疑。狐狸笑着说：“不相信的话，你跟我一起去森林里走一走，看看别的动物怕不怕我。”

                    老虎同意了。狐狸走在前面，昂着头，样子很神气；大老虎紧紧跟在狐狸的后面。

                    小鹿、野猪和小鸟远远看见它们，全都吓得赶快跑掉了。老虎以为动物们真的怕狐狸，就放了狐狸。其实，大家怕的只是跟在后面的老虎。
                """.trimIndent()
            ),

            // HSK 3
            ArticleSeed(
                title = "古镇灯火",
                englishTitle = "Lanterns of the Old Canal Town",
                author = "周晚",
                category = "Folktale",
                hskLevel = 3,
                coverKey = "lantern",
                body = """
                    黄昏的时候，古镇变得格外宁静。太阳慢慢落下，暮色笼罩了石桥和古老的屋檐。河边的人家开始一盏一盏点亮红色的灯笼。

                    河水静静流淌，温暖的灯光倒映在水面上，像一条流动的星河。一条小船从石桥下面缓缓穿过，水面上散开了一圈一圈温柔的波纹。

                    老掌柜站在茶馆的门口，望着河面微笑。他记得自己小时候，每当黄昏来临，孩子们都会沿着石板路跑来跑去，看着灯火照亮整条街。

                    多年以后，虽然城市越来越热闹，但是这座古镇依旧保持着从前的习惯。每到晚上，无论谁经过石桥，都能看见那一片柔软的红光。

                    一位远方的过客停下脚步，抬头看着灯笼，轻声感叹：原来有些记忆，一直像河边的灯火一样，安静地等待着归人。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "塞翁失马",
                englishTitle = "The Old Frontiersman's Horse",
                author = "淮南子 · 改编",
                category = "Classic Fable",
                hskLevel = 3,
                coverKey = "horse",
                body = """
                    从前，在北方边塞附近住着一位老人，大家叫他塞翁。有一天晚上，老人养的一匹好马不小心跑丢了。

                    邻居们听说以后，都赶来安慰他。老人却平静地笑着说：“丢了一匹马，怎么知道这不是一件好事呢？”

                    过了几个月，那匹马居然自己回来了，而且还带回了一匹非常强壮的骏马。邻居们又来向他道喜，老人却摇头说：“这说不定会带来麻烦呢。”

                    老人的儿子非常喜欢骑马。有一天，他骑着新来的骏马出去玩，结果不小心从马背上摔了下来，摔断了一条腿。大家再次来安慰，老人依然淡定地说：“也许这反而是件幸事。”

                    一年以后，北方发生了战争，村里所有健康的年轻人都被派去打仗，很多人再也没有回来。老人的儿子因为腿伤留在了家里，父子俩平安地度过了难关。
                """.trimIndent()
            ),

            // HSK 4
            ArticleSeed(
                title = "秋天的笔记",
                englishTitle = "Notes from an Autumn Desk",
                author = "苏然",
                category = "Essay",
                hskLevel = 4,
                coverKey = "scholar",
                body = """
                    秋天是我最喜欢的季节。早晨的空气微凉，风吹过街角的银杏树，金黄的落叶一片一片飘落下来，像给大地盖上了一层薄薄的纸。

                    我习惯在午后整理书桌。翻开那本泛黄的笔记本，桌旁放着一支毛笔和一杯热茶。虽然现在大家常常使用手机记录生活，但是用笔在纸上写下文字，依然有一种特别的安心感。

                    每一次学习新的汉字，都像打开一扇小小的窗户。刚开始也许觉得陌生，读起来并不容易。只要保持耐心，每天读几页故事，记住几个有用的词语，进步就会在不知不觉中出现。

                    我们不必急着读完所有的书。阅读本来就是一场悠闲的旅行，沿着喜欢的句子慢慢前行，偶尔停下来欣赏窗外的阳光，就已经足够美好。
                """.trimIndent()
            ),

            // HSK 5
            ArticleSeed(
                title = "云端星河",
                englishTitle = "Sea of Stars Above the Clouds",
                author = "顾言",
                category = "Fantasy",
                hskLevel = 5,
                coverKey = "starlight",
                body = """
                    传说在最高的山峰之上，有一片永远不会消失的云海。每当夜色降临，弯月升起，无数金色的星星便会闪烁在靛蓝色的天空之中。

                    年轻的少年背着长剑，沿着古老的山路缓缓向上行走。微风掠过松林，雾气在他脚下散开，仿佛整个世界都在此刻陷入了寂静。

                    山顶的凉亭里，师父已经守候了很久。他没有回头，只是静静凝视着远方的星河，轻声说道：“你终于来了。这片云海看似平静，却藏着无数古老的秘密。”

                    少年走近石桌，看见上面刻着淡淡的符文，在月光下散发着微弱的银光。那一刻，他突然明白，真正的力量从来不是匆忙追求而来，而是在漫长的等待与坚持中慢慢苏醒。

                    星光洒在两人的身上，山风吹起少年的衣角，属于他的远方旅程，才刚刚开始。
                """.trimIndent()
            ),

            // HSK 6
            ArticleSeed(
                title = "深夜书局",
                englishTitle = "The Midnight Bookshop",
                author = "陆川",
                category = "Literary Story",
                hskLevel = 6,
                coverKey = "bookshop",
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
                scrollProgress = 0f,
                currentParagraphIndex = 0,
                isBookmarked = false,
                isImported = false,
                lastReadAt = 0L,
                createdAt = now - idx * 1000L
            )
        }
    }

    private data class ArticleSeed(
        val title: String,
        val englishTitle: String,
        val author: String,
        val category: String,
        val hskLevel: Int,
        val coverKey: String,
        val body: String
    )
}
