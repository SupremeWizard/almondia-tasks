package com.baer.hado.widget

import androidx.annotation.DrawableRes
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import com.baer.hado.R
import androidx.glance.color.ColorProvider as DayNightColorProvider

/**
 * The look shared by the People and Money widgets, after the web apps: cards on a quiet background, a small
 * colored tile with a line icon in front of each row, and an icon beside each heading.
 */

/** What a tile shows. The hue is the web apps' (0 to 359); the tile is a wash of it and the icon a darker shade. */
internal enum class TileKind(@DrawableRes val icon: Int, val hue: Int) {
    BANK(R.drawable.ic_line_bank, 255),
    TRANSFER(R.drawable.ic_line_transfer, 225),
    CHECK(R.drawable.ic_line_cheque, 40),
    CARD(R.drawable.ic_line_card, 235),
    INCOME(R.drawable.ic_line_trend, 150),
    GROCERIES(R.drawable.ic_line_cart, 145),
    FOOD(R.drawable.ic_line_fork, 25),
    UTILITIES(R.drawable.ic_line_bolt, 48),
    PHONE(R.drawable.ic_line_wifi, 200),
    INSURANCE(R.drawable.ic_line_umbrella, 215),
    HOME(R.drawable.ic_line_home, 175),
    HEALTH(R.drawable.ic_line_heart, 350),
    CAR(R.drawable.ic_line_car, 210),
    TRAVEL(R.drawable.ic_line_plane, 195),
    SCHOOL(R.drawable.ic_line_cap, 280),
    PET(R.drawable.ic_line_paw, 32),
    GIFT(R.drawable.ic_line_gift, 330),
    FUN(R.drawable.ic_line_play, 310),
    SHOPPING(R.drawable.ic_line_bag, 300),
    TAX(R.drawable.ic_line_receipt, 5),
    CASH(R.drawable.ic_line_card, 95),
    SUBSCRIPTION(R.drawable.ic_line_repeat, 265),
    INVESTING(R.drawable.ic_line_trend, 265),
    PIE(R.drawable.ic_line_pie, 235)
}

/**
 * Picks a tile from a name alone. Money's own pages pick by category, which the widget's feed does not carry, so
 * this reads the words of the label. Whole words only, so "carpet" is not a pet and "coffee" is not a fee.
 */
internal object TileLooks {
    private fun words(pattern: String) = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)

    private val BY_NAME: List<Pair<Regex, TileKind>> = listOf(
        words("transfer|zelle|venmo") to TileKind.TRANSFER,
        words("paycheck|payroll|salary|refund|dividend|income|reimbursement|deposit") to TileKind.INCOME,
        words("mortgage|loan|rent|hoa") to TileKind.BANK,
        words("visa|mastercard|amex|american express|discover|credit card|card") to TileKind.CARD,
        words("grocer|grocery|groceries|market|supermarket|costco|safeway|kroger|trader joe'?s|whole foods") to TileKind.GROCERIES,
        words("restaurant|dining|cafe|coffee|pizza|grill|kitchen|bakery|diner|doordash|uber eats|starbucks") to TileKind.FOOD,
        words("electric|electricity|power|energy|water|gas|utility|utilities|sewer|garbage|waste") to TileKind.UTILITIES,
        words("phone|mobile|wireless|internet|verizon|comcast|xfinity|t-mobile|at&t") to TileKind.PHONE,
        words("insurance|geico|allstate|state farm|progressive") to TileKind.INSURANCE,
        words("medical|health|pharmacy|dental|dentist|doctor|clinic|hospital") to TileKind.HEALTH,
        words("parking|toll|transit|uber|lyft|auto|car|vehicle|tesla|rivian") to TileKind.CAR,
        words("airlines?|airways|air|flight|hotel|travel|airbnb") to TileKind.TRAVEL,
        words("school|tuition|camp|daycare|education|college|university") to TileKind.SCHOOL,
        words("pet|pets|vet|veterinary|veterinarian") to TileKind.PET,
        words("gift|gifts|donation|charity") to TileKind.GIFT,
        words("netflix|spotify|hulu|disney|youtube|movie|movies|music|game|games|entertainment|theater") to TileKind.FUN,
        words("tax|taxes|irs|fee|fees") to TileKind.TAX,
        words("atm|cash") to TileKind.CASH,
        words("subscription|software|icloud|google|microsoft|adobe|openai|anthropic|claude|github") to TileKind.SUBSCRIPTION,
        words("amazon|shop|store|target|walmart|ikea|home depot|lowe'?s") to TileKind.SHOPPING,
        words("home|house|garden|gardener|plumber|cleaning|landscaping") to TileKind.HOME
    )

    private val BY_GROUP: List<Pair<Regex, TileKind>> = listOf(
        words("checking|savings|cash|bank") to TileKind.BANK,
        words("invest\\w*|brokerage|retirement|401k|401\\(k\\)|ira|stock\\w*|rsu\\w*|crypto") to TileKind.INVESTING,
        words("home|house|property|real estate") to TileKind.HOME,
        words("car|cars|vehicle|vehicles|auto") to TileKind.CAR,
        words("card|cards|credit") to TileKind.CARD,
        words("mortgage|loan|loans") to TileKind.BANK
    )

    /** The tile for a payment or a charge by its label, or null for a letter tile. */
    fun ofName(name: String): TileKind? = BY_NAME.firstOrNull { it.first.containsMatchIn(name) }?.second

    /** The tile for a part of net worth, such as "Investments" or "Home". */
    fun ofGroup(name: String): TileKind? = BY_GROUP.firstOrNull { it.first.containsMatchIn(name) }?.second

    /** The web apps' color for a name with no picture: steady for the same name, spread over the wheel. */
    fun hueOf(name: String): Int {
        var hue = 0
        for (c in name.lowercase()) hue = (hue * 31 + c.code) % 360
        return hue
    }

    /** The first letter or digit of a name, for a tile with no picture. */
    fun letter(name: String): String = name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
}

internal class TileColors(val back: ColorProvider, val ink: ColorProvider)

/** The colors of a feed widget. From the wallpaper's scheme where it has a role, fixed where it has none. */
internal class FeedColors(
    val frame: ColorProvider,
    val card: ColorProvider,
    val chip: ColorProvider,
    val text: ColorProvider,
    val muted: ColorProvider,
    val accent: ColorProvider,
    val selected: ColorProvider,
    val onSelected: ColorProvider,
    val good: ColorProvider,
    val goodBack: ColorProvider,
    val bad: ColorProvider,
    val badBack: ColorProvider,
    val warn: ColorProvider,
    val warnBack: ColorProvider,
    private val pick: (Color, Color) -> ColorProvider
) {
    fun tile(hue: Int): TileColors {
        val base = Color(ColorUtils.HSLToColor(floatArrayOf(hue.toFloat(), 0.65f, 0.48f)))
        return TileColors(
            back = pick(base.copy(alpha = 0.16f), base.copy(alpha = 0.26f)),
            ink = pick(lerp(INK_DAY, base, 0.62f), lerp(INK_NIGHT, base, 0.62f))
        )
    }

    companion object {
        private val INK_DAY = Color(0xFF191B22)
        private val INK_NIGHT = Color(0xFFE6E6EE)

        /** [forcedDark] is null when the widget follows the system's mode. */
        fun from(day: ColorScheme, night: ColorScheme, forcedDark: Boolean?, frameAlpha: Float = 1f): FeedColors {
            val alpha = frameAlpha.coerceIn(0f, 1f)
            val pick: (Color, Color) -> ColorProvider = { light, dark ->
                when (forcedDark) {
                    null -> DayNightColorProvider(day = light, night = dark)
                    true -> ColorProvider(dark)
                    false -> ColorProvider(light)
                }
            }
            return FeedColors(
                // By day the cards are the lightest thing; by night the background is the darkest.
                // The person may let the wallpaper show through the backdrop; the cards stay solid.
                frame = pick(
                    lerp(day.surface, day.surfaceVariant, 0.4f).copy(alpha = alpha), night.surface.copy(alpha = alpha)
                ),
                card = pick(lerp(day.surface, Color.White, 0.8f), lerp(night.surface, night.surfaceVariant, 0.22f)),
                chip = pick(lerp(day.surface, day.surfaceVariant, 0.85f), lerp(night.surface, night.surfaceVariant, 0.45f)),
                text = pick(day.onSurface, night.onSurface),
                muted = pick(day.onSurfaceVariant, night.onSurfaceVariant),
                accent = pick(day.primary, night.primary),
                selected = pick(day.primaryContainer, night.primaryContainer),
                onSelected = pick(day.onPrimaryContainer, night.onPrimaryContainer),
                good = pick(Color(0xFF146C34), Color(0xFF7DDA98)),
                goodBack = pick(Color(0xFFDDF5E3), Color(0xFF123A20)),
                bad = pick(day.error, night.error),
                badBack = pick(day.errorContainer, night.errorContainer),
                warn = pick(Color(0xFF8A4B00), Color(0xFFFFC982)),
                warnBack = pick(Color(0xFFFFE9CC), Color(0xFF40280A)),
                pick = pick
            )
        }
    }
}

/** Set by [FeedWidgetTheme]. */
internal val LocalFeedColors = staticCompositionLocalOf<FeedColors> { error("FeedWidgetTheme is missing") }

/** A tile with [kind]'s picture, or with the first letter of [name] in a color of its own. */
@Composable
internal fun FeedTile(kind: TileKind?, name: String, size: Dp = 32.dp, round: Boolean = false, hue: Int? = null) {
    val colors = LocalFeedColors.current.tile(hue ?: kind?.hue ?: TileLooks.hueOf(name))
    Box(
        modifier = GlanceModifier.size(size).cornerRadius(if (round) size / 2 else size * 0.3f).background(colors.back),
        contentAlignment = Alignment.Center
    ) {
        if (kind != null) {
            Image(
                provider = ImageProvider(kind.icon),
                contentDescription = null,
                modifier = GlanceModifier.size(size * 0.53f),
                colorFilter = ColorFilter.tint(colors.ink)
            )
        } else {
            FeedText(TileLooks.letter(name), (size.value * 0.44f).sp, colors.ink, medium = true)
        }
    }
}

/** A card. Glance draws at most ten children of a column: a longer list goes in with [FeedRows]. */
@Composable
internal fun FeedCard(action: Action? = null, content: @Composable () -> Unit) {
    val card = GlanceModifier
        .fillMaxWidth()
        .background(LocalFeedColors.current.card)
        .cornerRadius(18.dp)
        .padding(horizontal = 12.dp, vertical = 8.dp)
    Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(modifier = if (action != null) card.clickable(action) else card) { content() }
    }
}

/** Draws [items] one under the other, in groups small enough for Glance. For up to a hundred. */
@Composable
internal fun <T> FeedRows(items: List<T>, row: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        items.take(100).chunked(10).forEach { part ->
            Column(modifier = GlanceModifier.fillMaxWidth()) { part.forEach { row(it) } }
        }
    }
}

/** A heading over a card: an icon, the words, and on the right what the card adds up to. */
@Composable
internal fun FeedHeading(@DrawableRes icon: Int, text: String, right: String? = null) {
    val colors = LocalFeedColors.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = null,
            modifier = GlanceModifier.size(15.dp),
            colorFilter = ColorFilter.tint(colors.accent)
        )
        Spacer(GlanceModifier.width(6.dp))
        FeedText(text, 13.sp, colors.accent, medium = true, modifier = GlanceModifier.defaultWeight())
        if (right != null) {
            Spacer(GlanceModifier.width(8.dp))
            FeedText(right, 12.sp, colors.muted)
        }
    }
}

/** A pill with an icon and a few words: a button when it has an [action], a badge when it has none. */
@Composable
internal fun FeedChip(
    @DrawableRes icon: Int,
    label: String,
    back: ColorProvider,
    ink: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    action: Action? = null,
    height: Dp = 30.dp
) {
    val pill = modifier.height(height).cornerRadius(height / 2).background(back).padding(horizontal = 10.dp)
    Row(
        modifier = if (action != null) pill.clickable(action) else pill,
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = null,
            modifier = GlanceModifier.size(14.dp),
            colorFilter = ColorFilter.tint(ink)
        )
        Spacer(GlanceModifier.width(5.dp))
        FeedText(label, 12.sp, ink, medium = true)
    }
}

/** A row of a card: a tile, what it is with a line under it, and the amount with a line under it. */
@Composable
internal fun FeedRow(
    tile: @Composable () -> Unit,
    title: String,
    line: String?,
    lineColor: ColorProvider,
    amount: String?,
    amountColor: ColorProvider,
    under: String?,
    underColor: ColorProvider,
    open: Action
) {
    val colors = LocalFeedColors.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tile()
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            FeedText(title, 14.sp, colors.text, medium = true)
            if (line != null) FeedText(line, 12.sp, lineColor)
        }
        if (amount != null) {
            Spacer(GlanceModifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                FeedText(amount, 14.sp, amountColor, medium = true)
                if (under != null) FeedText(under, 12.sp, underColor)
            }
        }
    }
}
