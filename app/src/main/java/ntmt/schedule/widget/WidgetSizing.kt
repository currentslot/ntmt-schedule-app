package ntmt.schedule.widget

internal class WidgetSizing(widthDp: Int, heightDp: Int, scale: Float) {
    val compact = widthDp < 180 * scale
    val titleSp = if (compact) 12f else 14f
    val headerFits = heightDp >= 68 * scale && widthDp >= 150 * scale
    val treeFits = heightDp >= 92 * scale && widthDp >= 125 * scale
}
