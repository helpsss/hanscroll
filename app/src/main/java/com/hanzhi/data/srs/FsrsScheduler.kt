package com.hanzhi.data.srs

import androidx.compose.runtime.Immutable
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.data.local.SavedWordEntity
import java.util.Locale
import java.util.Random
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Anki-compatible 4-button review ratings for FSRS-5.
 */
enum class FsrsRating(val value: Int, val label: String) {
    AGAIN(1, "Again"),
    HARD(2, "Hard"),
    GOOD(3, "Good"),
    EASY(4, "Easy")
}

/**
 * Per-deck FSRS scheduling configuration.
 */
@Immutable
data class FsrsConfig(
    val desiredRetention: Double = 0.90,
    val learningStepsMinutes: String = DEFAULT_LEARNING_STEPS,
    val relearningStepsMinutes: String = DEFAULT_RELEARNING_STEPS,
    val maxIntervalDays: Int = DEFAULT_MAX_INTERVAL_DAYS,
    val enableFuzz: Boolean = true,
    val leechThreshold: Int = DEFAULT_LEECH_THRESHOLD
) {
    fun parsedLearningSteps(): IntArray = parseSteps(learningStepsMinutes, DEFAULT_LEARNING_ARRAY)
    fun parsedRelearningSteps(): IntArray = parseSteps(relearningStepsMinutes, DEFAULT_RELEARNING_ARRAY)
    fun clampedMaxIntervalDays(): Int = maxIntervalDays.coerceIn(7, DEFAULT_MAX_INTERVAL_DAYS)
    fun clampedLeechThreshold(): Int = leechThreshold.coerceIn(0, 99)

    companion object {
        const val DEFAULT_LEARNING_STEPS = "1 10"
        const val DEFAULT_RELEARNING_STEPS = "10"
        const val DEFAULT_MAX_INTERVAL_DAYS = 36500
        const val DEFAULT_LEECH_THRESHOLD = 8
        private val DEFAULT_LEARNING_ARRAY = intArrayOf(1, 10)
        private val DEFAULT_RELEARNING_ARRAY = intArrayOf(10)

        fun parseSteps(raw: String, fallback: IntArray = DEFAULT_LEARNING_ARRAY): IntArray {
            val parsed = raw
                .split(Regex("""[\s,;]+"""))
                .mapNotNull { token ->
                    val cleaned = token.trim().lowercase().removeSuffix("m")
                    when {
                        cleaned.endsWith("h") -> cleaned.removeSuffix("h").toIntOrNull()?.times(60)
                        cleaned.endsWith("d") -> cleaned.removeSuffix("d").toIntOrNull()?.times(1440)
                        else -> cleaned.toIntOrNull()
                    }
                }
                .filter { it in 1..4320 }
                .take(8)
            return if (parsed.isNotEmpty()) parsed.toIntArray() else fallback
        }

        fun normalizeStepsText(raw: String, fallback: String): String {
            val fallbackArr = parseSteps(fallback, DEFAULT_LEARNING_ARRAY)
            val arr = parseSteps(raw, fallbackArr)
            return arr.joinToString(" ")
        }

        fun fromDeck(deck: FlashcardDeckEntity): FsrsConfig = FsrsConfig(
            desiredRetention = deck.desiredRetention.toDouble().coerceIn(0.75, 0.97),
            learningStepsMinutes = deck.learningStepsMinutes,
            relearningStepsMinutes = deck.relearningStepsMinutes,
            maxIntervalDays = deck.maxIntervalDays,
            enableFuzz = deck.enableFuzz,
            leechThreshold = deck.leechThreshold
        )

        fun fromSettings(settings: ReaderSettings): FsrsConfig = FsrsConfig(
            desiredRetention = settings.fsrsDesiredRetention.toDouble().coerceIn(0.75, 0.97),
            learningStepsMinutes = settings.fsrsLearningSteps,
            relearningStepsMinutes = settings.fsrsRelearningSteps,
            maxIntervalDays = settings.fsrsMaxIntervalDays,
            enableFuzz = settings.fsrsEnableFuzz,
            leechThreshold = settings.fsrsLeechThreshold
        )
    }
}

/**
 * Computed next scheduling state for a single rating button.
 */
@Immutable
data class FsrsSchedule(
    val rating: FsrsRating,
    val newState: Int,
    val stability: Double,
    val difficulty: Double,
    val elapsedDays: Int,
    val scheduledDays: Int,
    val step: Int,
    val reps: Int,
    val lapses: Int,
    val nextReviewAt: Long,
    val label: String,
    val isLeech: Boolean = false
)

/**
 * Pure-Kotlin implementation of the FSRS-5 (Free Spaced Repetition Scheduler) algorithm
 * with customizable Anki-style learning/relearning steps, max interval cap, ±5% interval fuzz,
 * leech detection, and live interval previews.
 */
object FsrsScheduler {

    private const val DAY_MS = 86_400_000L
    private const val MINUTE_MS = 60_000L
    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0 // ~0.2345679 — ensures R(S, S) = 0.90

    // Standard FSRS-5 default parameter weights (w[0..18])
    private val W = doubleArrayOf(
        0.40255, // w0: initial stability for Again
        1.18385, // w1: initial stability for Hard
        3.17300, // w2: initial stability for Good
        15.69105, // w3: initial stability for Easy
        7.1949,  // w4: initial difficulty base
        0.5345,  // w5: initial difficulty grade exponent
        1.4604,  // w6: difficulty update delta
        0.0046,  // w7: difficulty mean reversion weight
        1.54575, // w8: recall stability base exponent
        0.1192,  // w9: recall stability S exponent
        1.01925, // w10: recall stability R exponent
        1.9395,  // w11: forget stability base
        0.11,    // w12: forget stability D exponent
        0.29605, // w13: forget stability S exponent
        2.2698,  // w14: forget stability R exponent
        0.2315,  // w15: hard penalty
        2.9898,  // w16: easy bonus
        0.51655, // w17: short-term stability scale
        0.6621   // w18: short-term stability grade offset
    )

    fun previewAll(
        card: SavedWordEntity,
        desiredRetention: Double = 0.90,
        now: Long = System.currentTimeMillis()
    ): Map<FsrsRating, FsrsSchedule> =
        previewAll(card, FsrsConfig(desiredRetention = desiredRetention), now)

    fun previewAll(
        card: SavedWordEntity,
        config: FsrsConfig,
        now: Long = System.currentTimeMillis()
    ): Map<FsrsRating, FsrsSchedule> {
        return FsrsRating.entries.associateWith { rating ->
            schedule(card, rating, config, now, applyFuzz = false)
        }
    }

    fun schedule(
        card: SavedWordEntity,
        rating: FsrsRating,
        desiredRetention: Double = 0.90,
        now: Long = System.currentTimeMillis()
    ): FsrsSchedule =
        schedule(card, rating, FsrsConfig(desiredRetention = desiredRetention), now, applyFuzz = false)

    fun schedule(
        card: SavedWordEntity,
        rating: FsrsRating,
        config: FsrsConfig,
        now: Long = System.currentTimeMillis(),
        applyFuzz: Boolean = false,
        fuzzRandom: Random? = null
    ): FsrsSchedule {
        val retention = config.desiredRetention.coerceIn(0.70, 0.97)
        val maxInterval = config.clampedMaxIntervalDays()
        val learningSteps = config.parsedLearningSteps()
        val relearningSteps = config.parsedRelearningSteps()
        val leechThreshold = config.clampedLeechThreshold()
        val elapsedDays = if (card.lastReviewedAt > 0L) {
            ((now - card.lastReviewedAt).coerceAtLeast(0L) / DAY_MS).toInt()
        } else {
            0
        }

        val currentState = normalizeState(card)
        val prevS = card.fsrsStability.coerceAtLeast(0.0)
        val prevD = card.fsrsDifficulty.coerceIn(0.0, 10.0)

        return when (currentState) {
            CardState.NEW -> scheduleNew(card, rating, retention, learningSteps, maxInterval, now)
            CardState.LEARNING -> scheduleLearning(
                card, rating, retention, learningSteps, maxInterval, elapsedDays, prevS, prevD, now
            )
            CardState.RELEARNING -> scheduleRelearning(
                card, rating, retention, relearningSteps, maxInterval, leechThreshold, elapsedDays, prevS, prevD, now
            )
            else -> scheduleReview(
                card, rating, retention, relearningSteps, maxInterval, leechThreshold,
                elapsedDays, prevS, prevD, now,
                applyFuzz = applyFuzz && config.enableFuzz,
                fuzzRandom = fuzzRandom
            )
        }
    }

    private fun normalizeState(card: SavedWordEntity): Int {
        return if (card.cardState in CardState.NEW..CardState.RELEARNING) {
            card.cardState
        } else {
            CardState.NEW
        }
    }

    private fun scheduleNew(
        card: SavedWordEntity,
        rating: FsrsRating,
        retention: Double,
        learningSteps: IntArray,
        maxInterval: Int,
        now: Long
    ): FsrsSchedule {
        val s = initStability(rating.value)
        val d = initDifficulty(rating.value)

        return when (rating) {
            FsrsRating.AGAIN -> {
                val mins = learningSteps[0]
                buildStepSchedule(rating, CardState.LEARNING, s, d, 0, 0, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
            }
            FsrsRating.HARD -> {
                val mins = if (learningSteps.size >= 2) {
                    ((learningSteps[0] + learningSteps[1]) / 2.0).roundToInt().coerceAtLeast(learningSteps[0])
                } else {
                    (learningSteps[0] * 1.5).roundToInt().coerceAtLeast(learningSteps[0] + 1)
                }
                buildStepSchedule(rating, CardState.LEARNING, s, d, 0, 0, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
            }
            FsrsRating.GOOD -> {
                if (learningSteps.size >= 2) {
                    val mins = learningSteps[1]
                    buildStepSchedule(rating, CardState.LEARNING, s, d, 0, 1, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
                } else {
                    val days = nextIntervalDays(s, retention, maxInterval).coerceAtLeast(1)
                    buildDaySchedule(rating, CardState.REVIEW, s, d, 0, days, 0, card.repetitions + 1, card.lapses, now + days * DAY_MS)
                }
            }
            FsrsRating.EASY -> {
                val days = nextIntervalDays(s, retention, maxInterval).coerceIn(min(4, maxInterval), maxInterval)
                buildDaySchedule(rating, CardState.REVIEW, s, d, 0, days, 0, card.repetitions + 1, card.lapses, now + days * DAY_MS)
            }
        }
    }

    private fun scheduleLearning(
        card: SavedWordEntity,
        rating: FsrsRating,
        retention: Double,
        learningSteps: IntArray,
        maxInterval: Int,
        elapsedDays: Int,
        prevS: Double,
        prevD: Double,
        now: Long
    ): FsrsSchedule {
        val sBase = if (prevS > 0.0) prevS else initStability(rating.value)
        val dBase = if (prevD > 0.0) prevD else initDifficulty(rating.value)
        val s = shortTermStability(sBase, rating.value)
        val d = nextDifficulty(dBase, rating.value)

        return when (rating) {
            FsrsRating.AGAIN -> {
                val mins = learningSteps[0]
                buildStepSchedule(rating, CardState.LEARNING, s, d, elapsedDays, 0, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
            }
            FsrsRating.HARD -> {
                val curStep = card.fsrsStep.coerceIn(0, learningSteps.lastIndex)
                val mins = if (curStep + 1 < learningSteps.size) {
                    ((learningSteps[curStep] + learningSteps[curStep + 1]) / 2.0).roundToInt().coerceAtLeast(learningSteps[curStep])
                } else {
                    (learningSteps[curStep] * 1.5).roundToInt().coerceAtLeast(learningSteps[curStep] + 1)
                }
                buildStepSchedule(rating, CardState.LEARNING, s, d, elapsedDays, curStep, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
            }
            FsrsRating.GOOD -> {
                val nextStep = card.fsrsStep + 1
                if (nextStep < learningSteps.size) {
                    val mins = learningSteps[nextStep]
                    buildStepSchedule(rating, CardState.LEARNING, s, d, elapsedDays, nextStep, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
                } else {
                    val days = nextIntervalDays(s, retention, maxInterval).coerceAtLeast(1)
                    buildDaySchedule(rating, CardState.REVIEW, s, d, elapsedDays, days, 0, card.repetitions + 1, card.lapses, now + days * DAY_MS)
                }
            }
            FsrsRating.EASY -> {
                val days = nextIntervalDays(s * 1.25, retention, maxInterval).coerceIn(min(4, maxInterval), maxInterval)
                buildDaySchedule(rating, CardState.REVIEW, s, d, elapsedDays, days, 0, card.repetitions + 1, card.lapses, now + days * DAY_MS)
            }
        }
    }

    private fun scheduleRelearning(
        card: SavedWordEntity,
        rating: FsrsRating,
        retention: Double,
        relearningSteps: IntArray,
        maxInterval: Int,
        leechThreshold: Int,
        elapsedDays: Int,
        prevS: Double,
        prevD: Double,
        now: Long
    ): FsrsSchedule {
        val sBase = if (prevS > 0.0) prevS else 1.0
        val dBase = if (prevD > 0.0) prevD else 6.0
        val s = shortTermStability(sBase, rating.value)
        val d = nextDifficulty(dBase, rating.value)

        return when (rating) {
            FsrsRating.AGAIN -> {
                val mins = relearningSteps[0]
                val newLapses = card.lapses + 1
                val hitLeech = leechThreshold > 0 && newLapses >= leechThreshold
                buildStepSchedule(
                    rating, CardState.RELEARNING, s, d, elapsedDays, 0,
                    card.repetitions + 1, newLapses, now + mins * MINUTE_MS, mins,
                    isLeech = hitLeech
                )
            }
            FsrsRating.HARD -> {
                val curStep = card.fsrsStep.coerceIn(0, relearningSteps.lastIndex)
                val mins = if (curStep + 1 < relearningSteps.size) {
                    ((relearningSteps[curStep] + relearningSteps[curStep + 1]) / 2.0).roundToInt().coerceAtLeast(relearningSteps[curStep])
                } else {
                    (relearningSteps[curStep] * 1.5).roundToInt().coerceAtLeast(relearningSteps[curStep] + 1)
                }
                buildStepSchedule(rating, CardState.RELEARNING, s, d, elapsedDays, curStep, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
            }
            FsrsRating.GOOD -> {
                val nextStep = card.fsrsStep + 1
                if (nextStep < relearningSteps.size) {
                    val mins = relearningSteps[nextStep]
                    buildStepSchedule(rating, CardState.RELEARNING, s, d, elapsedDays, nextStep, card.repetitions + 1, card.lapses, now + mins * MINUTE_MS, mins)
                } else {
                    val days = nextIntervalDays(s, retention, maxInterval).coerceAtLeast(1)
                    buildDaySchedule(rating, CardState.REVIEW, s, d, elapsedDays, days, 0, card.repetitions + 1, card.lapses, now + days * DAY_MS)
                }
            }
            FsrsRating.EASY -> {
                val days = (nextIntervalDays(s, retention, maxInterval) + 2).coerceIn(min(3, maxInterval), maxInterval)
                buildDaySchedule(rating, CardState.REVIEW, s, d, elapsedDays, days, 0, card.repetitions + 1, card.lapses, now + days * DAY_MS)
            }
        }
    }

    private fun scheduleReview(
        card: SavedWordEntity,
        rating: FsrsRating,
        retention: Double,
        relearningSteps: IntArray,
        maxInterval: Int,
        leechThreshold: Int,
        elapsedDays: Int,
        prevS: Double,
        prevD: Double,
        now: Long,
        applyFuzz: Boolean,
        fuzzRandom: Random?
    ): FsrsSchedule {
        val prevInterval = card.fsrsScheduledDays.coerceAtLeast(1)
        val sBase = if (prevS > 0.0) prevS else prevInterval.toDouble()
        val dBase = if (prevD > 0.0) prevD else 5.0
        val r = retrievability(elapsedDays.coerceAtLeast(0).toDouble(), sBase)
        val newD = nextDifficulty(dBase, rating.value)

        return if (rating == FsrsRating.AGAIN) {
            val forgetS = nextForgetStability(newD, sBase, r).coerceAtLeast(0.1)
            val mins = relearningSteps[0]
            val newLapses = card.lapses + 1
            val hitLeech = leechThreshold > 0 && newLapses >= leechThreshold
            buildStepSchedule(
                rating = rating,
                newState = CardState.RELEARNING,
                s = forgetS,
                d = newD,
                elapsedDays = elapsedDays,
                step = 0,
                reps = card.repetitions + 1,
                lapses = newLapses,
                nextReviewAt = now + mins * MINUTE_MS,
                stepMinutes = mins,
                isLeech = hitLeech
            )
        } else {
            val recallS = nextRecallStability(newD, sBase, r, rating.value).coerceAtLeast(0.5)
            val rawDays = nextIntervalDays(recallS, retention, maxInterval)

            // Guarantee strictly ordered Anki-style intervals: Hard < Good < Easy (clamped to maxInterval)
            val hardS = nextRecallStability(nextDifficulty(dBase, FsrsRating.HARD.value), sBase, r, FsrsRating.HARD.value)
            val goodS = nextRecallStability(nextDifficulty(dBase, FsrsRating.GOOD.value), sBase, r, FsrsRating.GOOD.value)
            val hardDays = min(nextIntervalDays(hardS, retention, maxInterval), max(1, (prevInterval * 1.2).roundToInt())).coerceIn(1, maxInterval)
            val goodDays = max(nextIntervalDays(goodS, retention, maxInterval), min(hardDays + 1, maxInterval)).coerceIn(1, maxInterval)
            val easyDays = max(rawDays, min(goodDays + 1, maxInterval)).coerceIn(1, maxInterval)

            val baseDays = when (rating) {
                FsrsRating.HARD -> hardDays
                FsrsRating.GOOD -> goodDays
                FsrsRating.EASY -> easyDays
                FsrsRating.AGAIN -> 1
            }
            val finalDays = if (applyFuzz && baseDays >= 3) {
                applyIntervalFuzz(
                    days = baseDays,
                    maxInterval = maxInterval,
                    rng = fuzzRandom ?: Random(now xor (card.hanzi.hashCode().toLong() * 31L))
                )
            } else {
                baseDays
            }

            buildDaySchedule(
                rating = rating,
                newState = CardState.REVIEW,
                s = recallS,
                d = newD,
                elapsedDays = elapsedDays,
                days = finalDays,
                step = 0,
                reps = card.repetitions + 1,
                lapses = card.lapses,
                nextReviewAt = now + finalDays * DAY_MS
            )
        }
    }

    internal fun applyIntervalFuzz(days: Int, maxInterval: Int, rng: Random): Int {
        if (days < 3) return days.coerceIn(1, maxInterval)
        val delta = max(1, (days * 0.05).roundToInt())
        val low = max(2, days - delta)
        val high = min(maxInterval, days + delta)
        if (high <= low) return low.coerceIn(1, maxInterval)
        return (low + rng.nextInt(high - low + 1)).coerceIn(1, maxInterval)
    }

    private fun buildStepSchedule(
        rating: FsrsRating,
        newState: Int,
        s: Double,
        d: Double,
        elapsedDays: Int,
        step: Int,
        reps: Int,
        lapses: Int,
        nextReviewAt: Long,
        stepMinutes: Int,
        isLeech: Boolean = false
    ): FsrsSchedule {
        return FsrsSchedule(
            rating = rating,
            newState = newState,
            stability = s,
            difficulty = d,
            elapsedDays = elapsedDays,
            scheduledDays = 0,
            step = step,
            reps = reps,
            lapses = lapses,
            nextReviewAt = nextReviewAt,
            label = formatMinutes(stepMinutes),
            isLeech = isLeech
        )
    }

    private fun buildDaySchedule(
        rating: FsrsRating,
        newState: Int,
        s: Double,
        d: Double,
        elapsedDays: Int,
        days: Int,
        step: Int,
        reps: Int,
        lapses: Int,
        nextReviewAt: Long
    ): FsrsSchedule {
        return FsrsSchedule(
            rating = rating,
            newState = newState,
            stability = s,
            difficulty = d,
            elapsedDays = elapsedDays,
            scheduledDays = days,
            step = step,
            reps = reps,
            lapses = lapses,
            nextReviewAt = nextReviewAt,
            label = formatDays(days)
        )
    }

    fun applySchedule(
        card: SavedWordEntity,
        schedule: FsrsSchedule,
        now: Long = System.currentTimeMillis()
    ): SavedWordEntity {
        return card.copy(
            cardState = schedule.newState,
            fsrsStability = schedule.stability,
            fsrsDifficulty = schedule.difficulty,
            fsrsElapsedDays = schedule.elapsedDays,
            fsrsScheduledDays = schedule.scheduledDays,
            fsrsStep = schedule.step,
            repetitions = schedule.reps,
            lapses = schedule.lapses,
            suspended = if (schedule.isLeech) true else card.suspended,
            nextReviewAt = schedule.nextReviewAt,
            lastReviewedAt = now,
            buriedUntil = 0L
        )
    }

    fun retrievability(elapsedDays: Double, stability: Double): Double {
        if (stability <= 0.0) return 0.0
        val t = elapsedDays.coerceAtLeast(0.0)
        return (1.0 + FACTOR * t / stability).pow(DECAY).coerceIn(0.0, 1.0)
    }

    fun currentRetrievability(card: SavedWordEntity, now: Long = System.currentTimeMillis()): Double {
        if (card.fsrsStability <= 0.0 || card.lastReviewedAt <= 0L) return 0.0
        val elapsedDays = ((now - card.lastReviewedAt).coerceAtLeast(0L).toDouble()) / DAY_MS.toDouble()
        return retrievability(elapsedDays, card.fsrsStability)
    }

    private fun initStability(rating: Int): Double {
        return max(0.1, W[(rating - 1).coerceIn(0, 3)])
    }

    private fun initDifficulty(rating: Int): Double {
        return (W[4] - exp(W[5] * (rating - 1)) + 1.0).coerceIn(1.0, 10.0)
    }

    private fun nextDifficulty(d: Double, rating: Int): Double {
        val delta = -W[6] * (rating - 3)
        val damped = d + delta * (10.0 - d) / 9.0
        val d0Easy = initDifficulty(FsrsRating.EASY.value)
        return (W[7] * d0Easy + (1.0 - W[7]) * damped).coerceIn(1.0, 10.0)
    }

    private fun shortTermStability(s: Double, rating: Int): Double {
        return max(0.1, s * exp(W[17] * (rating - 3 + W[18])))
    }

    private fun nextRecallStability(d: Double, s: Double, r: Double, rating: Int): Double {
        val hardPenalty = if (rating == FsrsRating.HARD.value) W[15] else 1.0
        val easyBonus = if (rating == FsrsRating.EASY.value) W[16] else 1.0
        val factor = exp(W[8]) *
            (11.0 - d) *
            s.pow(-W[9]) *
            (exp((1.0 - r) * W[10]) - 1.0) *
            hardPenalty *
            easyBonus
        return max(0.1, s * (1.0 + factor))
    }

    private fun nextForgetStability(d: Double, s: Double, r: Double): Double {
        return max(
            0.1,
            W[11] * d.pow(-W[12]) * ((s + 1.0).pow(W[13]) - 1.0) * exp((1.0 - r) * W[14])
        )
    }

    private fun nextIntervalDays(
        stability: Double,
        desiredRetention: Double,
        maxIntervalDays: Int = FsrsConfig.DEFAULT_MAX_INTERVAL_DAYS
    ): Int {
        val raw = stability / FACTOR * (desiredRetention.pow(1.0 / DECAY) - 1.0)
        return raw.roundToInt().coerceIn(1, maxIntervalDays.coerceAtLeast(1))
    }

    fun formatMinutes(minutes: Int): String = when {
        minutes < 60 -> "${minutes}m"
        minutes < 1440 -> "${(minutes / 60.0).roundToInt()}h"
        else -> formatDays((minutes / 1440.0).roundToInt())
    }

    fun formatDays(days: Int): String = when {
        days <= 0 -> "Now"
        days < 30 -> "${days}d"
        days < 365 -> {
            val months = days / 30.0
            if (months >= 10.0) "${months.roundToInt()}mo"
            else String.format(Locale.US, "%.1fmo", months)
        }
        else -> {
            val years = days / 365.0
            if (years >= 10.0) "${years.roundToInt()}y"
            else String.format(Locale.US, "%.1fy", years)
        }
    }
}

/**
 * Result of building an Anki-faithful Recognition study queue.
 */
data class AnkiQueueResult(
    val queue: List<SavedWordEntity>,
    val newCount: Int,
    val learnCount: Int,
    val reviewCount: Int,
    val nextWaitMinutes: Int?
)

/**
 * Implements Anki v3 intraday queue rotation with a 20-minute Learn-Ahead limit:
 * - Pressing Again (1m) or Good on Step 1 (10m) keeps the card in active rotation
 *   rather than stranding the learner on a wait screen.
 * - If other due/new/learning cards exist, a just-reviewed card is rotated a few slots back
 *   so it isn't shown back-to-back; if it is the last card left, it returns immediately until graduated.
 */
object AnkiQueueBuilder {

    const val LEARN_AHEAD_MS: Long = 20L * 60_000L

    fun isNew(word: SavedWordEntity): Boolean =
        word.cardState == CardState.NEW && word.repetitions == 0

    fun isLearning(word: SavedWordEntity): Boolean =
        word.cardState == CardState.LEARNING || word.cardState == CardState.RELEARNING

    fun isReview(word: SavedWordEntity): Boolean =
        word.cardState == CardState.REVIEW

    fun orderNewCards(
        cards: List<SavedWordEntity>,
        cardOrder: DeckCardOrder,
        shuffleSeed: Long,
        frequencyTierProvider: (String) -> Int = { 99 }
    ): List<SavedWordEntity> {
        if (cards.size <= 1) return cards
        return when (cardOrder) {
            DeckCardOrder.SEQUENTIAL -> cards.sortedBy { it.nextReviewAt }
            DeckCardOrder.RANDOM -> {
                val stable = cards.sortedWith(compareBy<SavedWordEntity> { it.nextReviewAt }.thenBy { it.hanzi })
                val mutable = ArrayList(stable)
                val rng = Random(shuffleSeed)
                for (i in mutable.lastIndex downTo 1) {
                    val j = rng.nextInt(i + 1)
                    val tmp = mutable[i]
                    mutable[i] = mutable[j]
                    mutable[j] = tmp
                }
                mutable
            }
            DeckCardOrder.FREQUENCY -> {
                cards.sortedWith(
                    compareBy<SavedWordEntity> { card ->
                        val raw = frequencyTierProvider(card.hanzi)
                        if (raw in 1..3) raw else 99
                    }.thenBy { it.hanzi.length }
                        .thenBy { (it.hanzi.hashCode().toLong() * 2654435761L) xor shuffleSeed }
                )
            }
        }
    }

    private fun <T> interleaveRoundRobin(buckets: List<List<T>>): List<T> {
        val nonEmpty = buckets.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return emptyList()
        if (nonEmpty.size == 1) return nonEmpty[0]
        val total = nonEmpty.sumOf { it.size }
        val out = ArrayList<T>(total)
        var index = 0
        var added = true
        while (added) {
            added = false
            for (bucket in nonEmpty) {
                if (index < bucket.size) {
                    out.add(bucket[index])
                    added = true
                }
            }
            index++
        }
        return out
    }

    fun build(
        scopedWords: List<SavedWordEntity>,
        now: Long,
        newRemaining: Int,
        reviewRemaining: Int,
        lastReviewedHanzi: String? = null,
        cardOrder: DeckCardOrder = DeckCardOrder.SEQUENTIAL,
        shuffleSeed: Long = 0L,
        frequencyTierProvider: (String) -> Int = { 99 }
    ): AnkiQueueResult {
        val learnAheadCutoff = now + LEARN_AHEAD_MS

        val dueLearnNow = scopedWords
            .filter { isLearning(it) && it.nextReviewAt <= now }
            .sortedBy { it.nextReviewAt }

        val learnAhead = scopedWords
            .filter { isLearning(it) && it.nextReviewAt > now && it.nextReviewAt <= learnAheadCutoff }
            .sortedBy { it.nextReviewAt }

        val dueReviews = scopedWords
            .filter { isReview(it) && it.nextReviewAt <= now }
            .sortedBy { it.nextReviewAt }
            .take(reviewRemaining.coerceAtLeast(0))

        val newCards = orderNewCards(
            cards = scopedWords.filter { isNew(it) },
            cardOrder = cardOrder,
            shuffleSeed = shuffleSeed,
            frequencyTierProvider = frequencyTierProvider
        ).take(newRemaining.coerceAtLeast(0))

        val combined = ArrayList<SavedWordEntity>(
            dueLearnNow.size + dueReviews.size + newCards.size + learnAhead.size
        )
        combined.addAll(dueLearnNow)
        combined.addAll(dueReviews)
        combined.addAll(newCards)
        combined.addAll(learnAhead)

        // Avoid repeating the exact same card back-to-back when other cards are in rotation
        if (lastReviewedHanzi != null && combined.size >= 2 && combined[0].hanzi == lastReviewedHanzi) {
            val justReviewed = combined.removeAt(0)
            val insertAt = minOf(3, combined.size)
            combined.add(insertAt, justReviewed)
        }

        val farLearningMs = if (combined.isEmpty()) {
            scopedWords
                .filter { isLearning(it) && it.nextReviewAt > learnAheadCutoff }
                .minOfOrNull { it.nextReviewAt }
        } else null

        val waitMinutes = farLearningMs?.let { (((it - now) / 60_000L).toInt()).coerceAtLeast(1) }

        return AnkiQueueResult(
            queue = combined,
            newCount = newCards.size,
            learnCount = dueLearnNow.size + learnAhead.size,
            reviewCount = dueReviews.size,
            nextWaitMinutes = waitMinutes
        )
    }

    data class DeckQueueSpec(
        val words: List<SavedWordEntity>,
        val newRemaining: Int,
        val reviewRemaining: Int,
        val cardOrder: DeckCardOrder = DeckCardOrder.SEQUENTIAL,
        val shuffleSeed: Long = 0L
    )

    /**
     * Builds an Anki-style parent Study All queue:
     * - Each included sub-deck enforces its own daily limits and card ordering independently.
     * - Due reviews and new cards are interleaved round-robin across sub-decks.
     * - Optional [parentNewRemaining] and [parentReviewRemaining] enforce Study All's combined
     *   daily parent caps without mutating any sub-deck's settings.
     */
    fun buildMultiDeck(
        deckSpecs: List<DeckQueueSpec>,
        now: Long,
        lastReviewedHanzi: String? = null,
        frequencyTierProvider: (String) -> Int = { 99 },
        parentNewRemaining: Int? = null,
        parentReviewRemaining: Int? = null
    ): AnkiQueueResult {
        val learnAheadCutoff = now + LEARN_AHEAD_MS

        val dueLearnNow = ArrayList<SavedWordEntity>()
        val learnAhead = ArrayList<SavedWordEntity>()
        val reviewBuckets = ArrayList<List<SavedWordEntity>>(deckSpecs.size)
        val newBuckets = ArrayList<List<SavedWordEntity>>(deckSpecs.size)
        var farLearningMs: Long? = null

        for (spec in deckSpecs) {
            val words = spec.words
            if (words.isEmpty()) continue

            dueLearnNow.addAll(words.filter { isLearning(it) && it.nextReviewAt <= now })
            learnAhead.addAll(words.filter { isLearning(it) && it.nextReviewAt > now && it.nextReviewAt <= learnAheadCutoff })

            val revCap = spec.reviewRemaining.coerceAtLeast(0)
            if (revCap > 0) {
                val deckReviews = words
                    .filter { isReview(it) && it.nextReviewAt <= now }
                    .sortedBy { it.nextReviewAt }
                    .take(revCap)
                if (deckReviews.isNotEmpty()) {
                    reviewBuckets.add(deckReviews)
                }
            }

            val newCap = spec.newRemaining.coerceAtLeast(0)
            if (newCap > 0) {
                val deckNew = orderNewCards(
                    cards = words.filter { isNew(it) },
                    cardOrder = spec.cardOrder,
                    shuffleSeed = spec.shuffleSeed,
                    frequencyTierProvider = frequencyTierProvider
                ).take(newCap)
                if (deckNew.isNotEmpty()) {
                    newBuckets.add(deckNew)
                }
            }

            val deckFar = words
                .filter { isLearning(it) && it.nextReviewAt > learnAheadCutoff }
                .minOfOrNull { it.nextReviewAt }
            if (deckFar != null && (farLearningMs == null || deckFar < farLearningMs)) {
                farLearningMs = deckFar
            }
        }

        dueLearnNow.sortBy { it.nextReviewAt }
        learnAhead.sortBy { it.nextReviewAt }
        val interleavedReviews = interleaveRoundRobin(reviewBuckets)
        val interleavedNew = interleaveRoundRobin(newBuckets)
        val dueReviews = if (parentReviewRemaining != null) {
            interleavedReviews.take(parentReviewRemaining.coerceAtLeast(0))
        } else {
            interleavedReviews
        }
        val newCards = if (parentNewRemaining != null) {
            interleavedNew.take(parentNewRemaining.coerceAtLeast(0))
        } else {
            interleavedNew
        }

        val combined = ArrayList<SavedWordEntity>(
            dueLearnNow.size + dueReviews.size + newCards.size + learnAhead.size
        )
        combined.addAll(dueLearnNow)
        combined.addAll(dueReviews)
        combined.addAll(newCards)
        combined.addAll(learnAhead)

        if (lastReviewedHanzi != null && combined.size >= 2 && combined[0].hanzi == lastReviewedHanzi) {
            val justReviewed = combined.removeAt(0)
            val insertAt = minOf(3, combined.size)
            combined.add(insertAt, justReviewed)
        }

        val waitMinutes = if (combined.isEmpty()) {
            farLearningMs?.let { (((it - now) / 60_000L).toInt()).coerceAtLeast(1) }
        } else null

        return AnkiQueueResult(
            queue = combined,
            newCount = newCards.size,
            learnCount = dueLearnNow.size + learnAhead.size,
            reviewCount = dueReviews.size,
            nextWaitMinutes = waitMinutes
        )
    }
}
