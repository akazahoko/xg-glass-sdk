package com.xgglass.core

import kotlin.math.roundToInt

/**
 * Pure-Kotlin bilingual (English / Hong Kong Cantonese) obstacle narration and ranking helpers.
 *
 * Extracted from the Blind Helper entry so other vision-assist apps can produce consistent
 * spoken warnings, distance phrasing, hazard priorities, and false-positive filtering.
 */
object ObstacleNarration {
    private val NAVIGATION_PRIORITY_LABELS = setOf(
        "door", "closed door", "glass door", "stairs", "escalator",
        "curb", "drop_off", "pillar", "wall", "wall_or_door",
    )

    /** Spoken direction phrase for a 5-sector direction. */
    fun directionPhrase(direction: DirectionSector, cantonese: Boolean): String = if (cantonese) {
        when (direction) {
            DirectionSector.LEFT -> "左邊"
            DirectionSector.FRONT_LEFT -> "左前"
            DirectionSector.FRONT -> "正前"
            DirectionSector.FRONT_RIGHT -> "右前"
            DirectionSector.RIGHT -> "右邊"
        }
    } else {
        when (direction) {
            DirectionSector.LEFT -> "left"
            DirectionSector.FRONT_LEFT -> "front left"
            DirectionSector.FRONT -> "front"
            DirectionSector.FRONT_RIGHT -> "front right"
            DirectionSector.RIGHT -> "right"
        }
    }

    /** Localizes a detector label into a concise spoken noun. */
    fun localizedObstacleNoun(label: String, cantonese: Boolean): String = if (cantonese) {
        when (label.trim().lowercase()) {
            "plant", "potted plant" -> "盆栽"
            "person" -> "人"
            "bicycle", "bike" -> "單車"
            "motorcycle" -> "電單車"
            "car", "vehicle", "bus", "truck", "taxi", "van" -> "車"
            "chair" -> "椅"
            "stool" -> "凳"
            "couch" -> "梳化"
            "bed" -> "床"
            "bench" -> "長凳"
            "table", "dining table" -> "檯"
            "desk" -> "書檯"
            "bag", "backpack", "handbag" -> "袋"
            "luggage", "suitcase" -> "行李"
            "tv", "laptop" -> "電腦"
            "monitor", "computer monitor" -> "電腦螢幕"
            "dog" -> "狗"
            "cat" -> "貓"
            "umbrella" -> "雨遮"
            "refrigerator" -> "雪櫃"
            "fire hydrant" -> "消防栓"
            "stop sign" -> "停車牌"
            "traffic light" -> "交通燈"
            "wall" -> "牆"
            "wall_or_door" -> "牆或門"
            "close_surface", "obstacle" -> "障礙物"
            "door", "closed door" -> "門"
            "glass door" -> "玻璃門"
            "elevator" -> "升降機"
            "stairs" -> "樓梯"
            "escalator" -> "扶手電梯"
            "curb" -> "路緣"
            "railing" -> "欄杆"
            "pillar" -> "柱"
            "pole" -> "柱"
            "bollard" -> "防撞柱"
            "turnstile" -> "閘機"
            "gate" -> "大閘"
            "fence" -> "圍欄"
            "barrier" -> "路障"
            "traffic cone" -> "雪糕筒"
            "wet floor sign" -> "小心地滑牌"
            "shelf" -> "架"
            "cabinet" -> "櫃"
            "wardrobe" -> "衣櫃"
            "counter" -> "櫃檯"
            "trash can" -> "垃圾桶"
            "cart", "shopping cart", "luggage cart" -> "手推車"
            "wheelchair" -> "輪椅"
            "stroller" -> "BB車"
            "scooter" -> "滑板車"
            "ladder" -> "梯"
            "tree" -> "樹"
            "street lamp" -> "街燈柱"
            "mailbox" -> "郵筒"
            "traffic sign" -> "路牌"
            "vending machine" -> "自動販賣機"
            "box", "cardboard box", "crate" -> "紙箱"
            "bucket" -> "水桶"
            "puddle" -> "積水"
            "mirror" -> "鏡"
            "fan" -> "風扇"
            "fountain" -> "噴水池"
            "washing machine" -> "洗衣機"
            "printer" -> "打印機"
            "piano" -> "鋼琴"
            "treadmill" -> "跑步機"
            "tripod" -> "三腳架"
            "sink" -> "洗手盆"
            "toilet" -> "馬桶"
            else -> "障礙物"
        }
    } else {
        when (label.trim().lowercase()) {
            "plant", "potted plant" -> "Plant"
            "person" -> "Person"
            "bicycle", "bike" -> "Bike"
            "motorcycle" -> "Motorcycle"
            "car", "vehicle", "taxi", "van" -> "Car"
            "bus" -> "Bus"
            "truck" -> "Truck"
            "chair" -> "Chair"
            "stool" -> "Stool"
            "couch" -> "Couch"
            "bed" -> "Bed"
            "bench" -> "Bench"
            "table", "dining table" -> "Table"
            "desk" -> "Desk"
            "backpack" -> "Backpack"
            "handbag" -> "Bag"
            "bag", "luggage", "suitcase" -> "Suitcase"
            "tv" -> "TV"
            "laptop" -> "Laptop"
            "monitor", "computer monitor" -> "Monitor"
            "dog" -> "Dog"
            "cat" -> "Cat"
            "umbrella" -> "Umbrella"
            "refrigerator" -> "Fridge"
            "fire hydrant" -> "Fire hydrant"
            "stop sign" -> "Stop sign"
            "traffic light" -> "Traffic light"
            "wall" -> "Wall"
            "wall_or_door" -> "Wall or door"
            "close_surface", "obstacle" -> "Obstacle"
            "door", "closed door" -> "Door"
            "glass door" -> "Glass door"
            "elevator" -> "Elevator"
            "stairs" -> "Stairs"
            "escalator" -> "Escalator"
            "curb" -> "Curb"
            "railing" -> "Railing"
            "pillar" -> "Pillar"
            "pole" -> "Pole"
            "bollard" -> "Bollard"
            "turnstile" -> "Turnstile"
            "gate" -> "Gate"
            "fence" -> "Fence"
            "barrier" -> "Barrier"
            "traffic cone" -> "Traffic cone"
            "wet floor sign" -> "Wet floor sign"
            "shelf" -> "Shelf"
            "cabinet" -> "Cabinet"
            "wardrobe" -> "Wardrobe"
            "counter" -> "Counter"
            "trash can" -> "Trash can"
            "cart", "shopping cart", "luggage cart" -> "Cart"
            "wheelchair" -> "Wheelchair"
            "stroller" -> "Stroller"
            "scooter" -> "Scooter"
            "ladder" -> "Ladder"
            "tree" -> "Tree"
            "street lamp" -> "Street lamp"
            "mailbox" -> "Mailbox"
            "traffic sign" -> "Traffic sign"
            "vending machine" -> "Vending machine"
            "box", "cardboard box", "crate" -> "Box"
            "bucket" -> "Bucket"
            "puddle" -> "Puddle"
            "mirror" -> "Mirror"
            "fan" -> "Fan"
            "fountain" -> "Fountain"
            "washing machine" -> "Washing machine"
            "printer" -> "Printer"
            "piano" -> "Piano"
            "treadmill" -> "Treadmill"
            "tripod" -> "Tripod"
            "sink" -> "Sink"
            "toilet" -> "Toilet"
            else -> label.trim().replaceFirstChar { it.uppercase() }.ifBlank { "Obstacle" }
        }
    }

    /** Half-metre spoken distance for obstacle warnings; null above 3.25 m or invalid. */
    fun formatShortObstacleDistance(distanceM: Float?, cantonese: Boolean): String? {
        if (distanceM == null || !distanceM.isFinite() || distanceM > 3.25f) return null
        return if (cantonese) {
            when {
                distanceM <= 0.85f -> "1米內"
                distanceM <= 1.25f -> "1米"
                distanceM <= 1.75f -> "1.5米"
                distanceM <= 2.25f -> "2米"
                distanceM <= 2.75f -> "2.5米"
                else -> "3米"
            }
        } else {
            when {
                distanceM <= 0.85f -> "under 1m"
                distanceM <= 1.25f -> "1m"
                distanceM <= 1.75f -> "1.5m"
                distanceM <= 2.25f -> "2m"
                distanceM <= 2.75f -> "2.5m"
                else -> "3m"
            }
        }
    }

    /** Approximate spoken distance used by Find Object guidance; null above 3.5 m or invalid. */
    fun formatApproxDistance(distanceM: Float?, cantonese: Boolean): String? {
        if (distanceM == null || !distanceM.isFinite() || distanceM > 3.5f) return null
        return if (cantonese) {
            when {
                distanceM <= 0.85f -> "1米內"
                distanceM <= 1.25f -> "1米"
                distanceM <= 1.75f -> "1.5米"
                distanceM <= 2.4f -> "2米"
                else -> "3米"
            }
        } else {
            when {
                distanceM <= 0.85f -> "under 1 meter"
                distanceM <= 1.25f -> "1 meter"
                distanceM <= 1.75f -> "1.5 meters"
                distanceM <= 2.4f -> "2 meters"
                else -> "3 meters"
            }
        }
    }

    /** Concise spoken spatial warning (includes distance only when close). */
    fun formatSpatialWarning(alert: SpatialAlert, cantonese: Boolean): String {
        if (alert.label.equals("drop_off", ignoreCase = true)) {
            return if (cantonese) "正前有落差" else "Drop-off ahead"
        }
        val distM = alert.distanceM?.takeIf { it.isFinite() }
        val showDistance = alert.distanceLevel == DistanceLevel.CLOSE || (distM != null && distM <= 1.5f)
        val shortDist = if (showDistance) formatShortObstacleDistance(distM, cantonese) else null
        val dir = directionPhrase(alert.direction, cantonese)
        val noun = localizedObstacleNoun(alert.label, cantonese)
        return if (cantonese) {
            if (shortDist != null) "${dir}有${noun}，${shortDist}" else "${dir}有${noun}"
        } else {
            if (shortDist != null) "$noun $dir, $shortDist" else "$noun $dir"
        }
    }

    /** True for generic labels that carry no semantic object class. */
    fun isGenericObstacleLabel(label: String): Boolean {
        val lower = label.trim().lowercase()
        return lower == "obstacle" || lower == "close_surface" || lower == "object"
    }

    /** Relative priority weight for hazard selection (navigation hazards > normal > fridge false positive). */
    fun obstaclePriorityWeight(label: String): Float = when (label.trim().lowercase()) {
        in NAVIGATION_PRIORITY_LABELS -> 1.6f
        "refrigerator" -> 0.45f
        else -> 1.0f
    }

    /** Filters low-confidence, tall doorway-like refrigerator detections. */
    fun shouldSuppressFridgeFalsePositive(item: DetectedItem): Boolean {
        if (!item.label.equals("refrigerator", ignoreCase = true)) return false
        val width = (item.box.right - item.box.left).coerceAtLeast(0f)
        val height = (item.box.bottom - item.box.top).coerceAtLeast(0f)
        return item.confidence < 0.62f && height >= 0.45f && height > width * 1.2f
    }

    /** Formats an obstacle sensitivity multiplier with a US decimal dot (`0.5..2.0`). */
    fun formatSensitivity(value: Float): String {
        val tenths = (value.coerceIn(0.5f, 2.0f) * 10f).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }
}
