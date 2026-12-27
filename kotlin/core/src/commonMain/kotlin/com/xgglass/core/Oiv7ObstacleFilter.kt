package com.xgglass.core

/**
 * Filters and normalizes Open Images V7 (601-class) detections into clean obstacle labels
 * suitable for blind-navigation alerts.
 *
 * Drops noisy non-obstacle categories (clothing, accessories, body parts, walls/backgrounds,
 * tiny tableware) while preserving physical obstacles such as doors, stairs, tables, chairs,
 * shelves, cabinets, trash cans, carts, wheelchairs, vehicles, and people.
 */
object Oiv7ObstacleFilter {
    private val IGNORED_LABELS: Set<String> = setOf(
        "clothing", "footwear", "trousers", "shorts", "jeans", "shirt", "jacket", "coat",
        "dress", "suit", "swimwear", "skirt", "miniskirt", "sock", "boot", "high heels",
        "sandal", "hat", "sun hat", "fedora", "cowboy hat", "sombrero", "helmet", "glasses",
        "sunglasses", "goggles", "scarf", "tie", "glove", "belt", "fashion accessory", "watch",
        "earrings", "necklace", "human face", "human head", "human hair", "human eye",
        "human ear", "human nose", "human mouth", "human beard", "human arm", "human hand",
        "human leg", "human foot", "human body", "mammal", "poster", "picture frame",
        "wall clock", "light switch", "curtain", "window blind", "ceiling fan", "skyscraper",
        "building", "house", "tower", "billboard", "scoreboard", "whiteboard", "chalkboard",
        "tile", "floor", "ceiling", "wall", "door handle", "window", "mirror", "lamp",
        "light bulb", "pillow", "towel", "blanket", "book", "pen", "paper", "bottle", "cup",
        "mug", "plate", "bowl", "fork", "knife", "spoon", "food", "fruit", "vegetable",
        "plant", "houseplant", "flower", "toy", "doll", "sports equipment", "land vehicle",
        "vehicle", "furniture", "computer keyboard", "computer mouse", "office supplies",
        "office building",
    )

    private val LABEL_SYNONYMS: Map<String, String> = mapOf(
        "man" to "person",
        "woman" to "person",
        "boy" to "person",
        "girl" to "person",
        "person" to "person",
        "door" to "door",
        "stairs" to "stairs",
        "table" to "table",
        "desk" to "table",
        "coffee table" to "table",
        "kitchen & dining room table" to "table",
        "billiard table" to "table",
        "nightstand" to "table",
        "countertop" to "table",
        "dining table" to "table",
        "chair" to "chair",
        "office chair" to "chair",
        "stool" to "chair",
        "bench" to "bench",
        "couch" to "couch",
        "sofa bed" to "couch",
        "loveseat" to "couch",
        "studio couch" to "couch",
        "bed" to "bed",
        "infant bed" to "bed",
        "shelf" to "shelf",
        "bookcase" to "shelf",
        "cabinetry" to "cabinet",
        "wardrobe" to "cabinet",
        "chest of drawers" to "cabinet",
        "drawer" to "cabinet",
        "cupboard" to "cabinet",
        "filing cabinet" to "cabinet",
        "closet" to "cabinet",
        "waste container" to "trash can",
        "cart" to "cart",
        "golf cart" to "cart",
        "wheelchair" to "wheelchair",
        "stretcher" to "wheelchair",
        "baby carriage" to "stroller",
        "bicycle" to "bicycle",
        "unicycle" to "bicycle",
        "motorcycle" to "motorcycle",
        "scooter" to "motorcycle",
        "segway" to "motorcycle",
        "car" to "car",
        "taxi" to "car",
        "van" to "car",
        "ambulance" to "car",
        "limousine" to "car",
        "bus" to "bus",
        "truck" to "truck",
        "ladder" to "ladder",
        "step stool" to "ladder",
        "tree" to "tree",
        "palm tree" to "tree",
        "christmas tree" to "tree",
        "street light" to "pole",
        "traffic light" to "traffic light",
        "traffic sign" to "traffic sign",
        "stop sign" to "stop sign",
        "fire hydrant" to "fire hydrant",
        "suitcase" to "luggage",
        "luggage and bags" to "luggage",
        "backpack" to "bag",
        "handbag" to "bag",
        "briefcase" to "bag",
        "messenger bag" to "bag",
        "potted plant" to "potted plant",
        "flowerpot" to "potted plant",
        "vending machine" to "vending machine",
        "box" to "box",
        "barrel" to "box",
    )

    fun filterAndNormalize(items: List<DetectedItem>): List<DetectedItem> {
        if (items.isEmpty()) return emptyList()
        val normalized = ArrayList<DetectedItem>(items.size)
        for (item in items) {
            val raw = item.label.trim().lowercase()
            if (raw.isEmpty() || raw in IGNORED_LABELS) continue
            val canonical = LABEL_SYNONYMS[raw] ?: raw
            normalized.add(item.copy(label = canonical))
        }
        if (normalized.isEmpty()) return emptyList()
        normalized.sortByDescending { it.confidence }

        val deduplicated = ArrayList<DetectedItem>(normalized.size)
        for (cand in normalized) {
            var suppressed = false
            for (kept in deduplicated) {
                if (YoloPostProcessor.iou(cand.box, kept.box) >= 0.75f) {
                    suppressed = true
                    break
                }
            }
            if (!suppressed) {
                deduplicated.add(cand)
            }
        }
        return deduplicated
    }
}
