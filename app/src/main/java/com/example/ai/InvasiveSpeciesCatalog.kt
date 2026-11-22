package com.example.ai

import java.util.Locale

data class InvasiveSpeciesInfo(
    val commonName: String,
    val scientificNames: List<String>,
    val commonKeywords: List<String>,
    val severity: String,
    val removalAdvice: String
)

/**
 * Curated watch list of 50+ high-priority agricultural, rangeland, and ecological invasive plants.
 * Cross-referenced against Pl@ntNet v2 taxonomic identifications (scientific names, synonyms,
 * and common names) to flag invasive targets accurately.
 */
object InvasiveSpeciesCatalog {

    val entries: List<InvasiveSpeciesInfo> = listOf(
        InvasiveSpeciesInfo(
            commonName = "Kudzu",
            scientificNames = listOf("pueraria montana", "pueraria lobata"),
            commonKeywords = listOf("kudzu", "japanese arrowroot"),
            severity = "High",
            removalAdvice = "Cut climbing vines at ground level and dig out or spot-treat the woody root crown repeatedly to exhaust starch reserves."
        ),
        InvasiveSpeciesInfo(
            commonName = "Japanese Knotweed",
            scientificNames = listOf("reynoutria japonica", "fallopia japonica", "polygonum cuspidatum"),
            commonKeywords = listOf("japanese knotweed", "fleeceflower"),
            severity = "High",
            removalAdvice = "Do not mow or rototill (fragments re-root). Bag all cut stems for disposal and apply targeted stem treatment in late summer."
        ),
        InvasiveSpeciesInfo(
            commonName = "Canada Thistle",
            scientificNames = listOf("cirsium arvense"),
            commonKeywords = listOf("canada thistle", "creeping thistle", "field thistle"),
            severity = "High",
            removalAdvice = "Cut repeatedly right before flowering to deplete creeping rootstocks; avoid tilling which spreads root fragments."
        ),
        InvasiveSpeciesInfo(
            commonName = "Bull Thistle",
            scientificNames = listOf("cirsium vulgare"),
            commonKeywords = listOf("bull thistle", "spear thistle"),
            severity = "Medium",
            removalAdvice = "Sever the taproot 2-4 inches below the soil surface before flower heads open and form wind-blown seeds."
        ),
        InvasiveSpeciesInfo(
            commonName = "Musk Thistle",
            scientificNames = listOf("carduus nutans"),
            commonKeywords = listOf("musk thistle", "nodding thistle"),
            severity = "High",
            removalAdvice = "Spade out rosettes below the root crown in spring or bag seed heads before dispersal."
        ),
        InvasiveSpeciesInfo(
            commonName = "Palmer Amaranth",
            scientificNames = listOf("amaranthus palmeri"),
            commonKeywords = listOf("palmer amaranth", "palmer pigweed", "carelessweed"),
            severity = "High",
            removalAdvice = "Hand-pull and bag plants before seed set; a single plant can produce hundreds of thousands of herbicide-resistant seeds."
        ),
        InvasiveSpeciesInfo(
            commonName = "Waterhemp",
            scientificNames = listOf("amaranthus tuberculatus", "amaranthus rudis"),
            commonKeywords = listOf("waterhemp", "tall waterhemp", "common waterhemp"),
            severity = "High",
            removalAdvice = "Remove before seed heads mature and rotate control methods to prevent resistant seed bank buildup."
        ),
        InvasiveSpeciesInfo(
            commonName = "Redroot Pigweed",
            scientificNames = listOf("amaranthus retroflexus"),
            commonKeywords = listOf("redroot pigweed", "rough pigweed"),
            severity = "Medium",
            removalAdvice = "Shallow-cultivate or hand-pull young seedlings before flowering to prevent heavy seed production."
        ),
        InvasiveSpeciesInfo(
            commonName = "Johnsongrass",
            scientificNames = listOf("sorghum halepense"),
            commonKeywords = listOf("johnsongrass", "johnson grass"),
            severity = "High",
            removalAdvice = "Dig out white creeping rhizomes completely or cut repeatedly before seed heads emerge."
        ),
        InvasiveSpeciesInfo(
            commonName = "Giant Hogweed",
            scientificNames = listOf("heracleum mantegazzianum"),
            commonKeywords = listOf("giant hogweed"),
            severity = "High",
            removalAdvice = "HAZARD: Sap causes severe phototoxic burns. Wear full protective gear and notify local agricultural extension for removal."
        ),
        InvasiveSpeciesInfo(
            commonName = "Poison Hemlock",
            scientificNames = listOf("conium maculatum"),
            commonKeywords = listOf("poison hemlock"),
            severity = "High",
            removalAdvice = "TOXIC: Wear gloves and eye protection. Dig out the entire taproot before flowering and bag material; never burn."
        ),
        InvasiveSpeciesInfo(
            commonName = "Wild Parsnip",
            scientificNames = listOf("pastinaca sativa"),
            commonKeywords = listOf("wild parsnip"),
            severity = "High",
            removalAdvice = "Wear long sleeves and gloves (sap causes burns in sunlight). Sever taproot below the crown before yellow umbels set seed."
        ),
        InvasiveSpeciesInfo(
            commonName = "Purple Loosestrife",
            scientificNames = listOf("lythrum salicaria"),
            commonKeywords = listOf("purple loosestrife"),
            severity = "High",
            removalAdvice = "Dig out entire woody root mass in moist soil and bag flower spikes to prevent millions of seeds from entering waterways."
        ),
        InvasiveSpeciesInfo(
            commonName = "Garlic Mustard",
            scientificNames = listOf("alliaria petiolata"),
            commonKeywords = listOf("garlic mustard"),
            severity = "High",
            removalAdvice = "Hand-pull entire plant including the S-shaped taproot in spring before seed pods ripen; bag and trash."
        ),
        InvasiveSpeciesInfo(
            commonName = "Field Bindweed",
            scientificNames = listOf("convolvulus arvensis"),
            commonKeywords = listOf("field bindweed", "creeping jenny"),
            severity = "High",
            removalAdvice = "Pull vines persistently every 2 weeks and mulch heavily; deep perennial roots require multi-season control."
        ),
        InvasiveSpeciesInfo(
            commonName = "Spotted Knapweed",
            scientificNames = listOf("centaurea stoebe", "centaurea maculosa"),
            commonKeywords = listOf("spotted knapweed"),
            severity = "High",
            removalAdvice = "Wear gloves and pull entire taproot when soil is moist before purple blooms set seed."
        ),
        InvasiveSpeciesInfo(
            commonName = "Yellow Starthistle",
            scientificNames = listOf("centaurea solstitialis"),
            commonKeywords = listOf("yellow starthistle", "yellow star-thistle"),
            severity = "High",
            removalAdvice = "Mow or pull at the early bolting to early flowering stage before spiny yellow heads produce viable seeds."
        ),
        InvasiveSpeciesInfo(
            commonName = "Leafy Spurge",
            scientificNames = listOf("euphorbia esula", "euphorbia virgata"),
            commonKeywords = listOf("leafy spurge"),
            severity = "High",
            removalAdvice = "Wear gloves (milky latex irritates skin). Combine repeated cutting with targeted root control; avoid tilling."
        ),
        InvasiveSpeciesInfo(
            commonName = "Cheatgrass",
            scientificNames = listOf("bromus tectorum"),
            commonKeywords = listOf("cheatgrass", "downy brome"),
            severity = "High",
            removalAdvice = "Pull or mow in early spring before purplish drooping seed heads mature and dry into fire fuel."
        ),
        InvasiveSpeciesInfo(
            commonName = "Common Ragweed",
            scientificNames = listOf("ambrosia artemisiifolia"),
            commonKeywords = listOf("common ragweed"),
            severity = "Medium",
            removalAdvice = "Pull or mow before late-summer pollen release and seed set."
        ),
        InvasiveSpeciesInfo(
            commonName = "Giant Ragweed",
            scientificNames = listOf("ambrosia trifida"),
            commonKeywords = listOf("giant ragweed", "horseweed ragweed"),
            severity = "High",
            removalAdvice = "Remove early before stems become woody and tall; mow or pull prior to pollen and seed set."
        ),
        InvasiveSpeciesInfo(
            commonName = "Horseweed / Marestail",
            scientificNames = listOf("erigeron canadensis", "conyza canadensis"),
            commonKeywords = listOf("horseweed", "marestail", "canadian horseweed"),
            severity = "Medium",
            removalAdvice = "Remove rosettes in fall or early spring before stems bolt and release wind-borne seeds."
        ),
        InvasiveSpeciesInfo(
            commonName = "Kochia",
            scientificNames = listOf("bassia scoparia", "kochia scoparia"),
            commonKeywords = listOf("kochia", "burningbush", "summer cypress"),
            severity = "High",
            removalAdvice = "Pull or cut before plants dry into tumbleweeds that scatter thousands of seeds across fields."
        ),
        InvasiveSpeciesInfo(
            commonName = "Russian Thistle",
            scientificNames = listOf("salsola tragus", "salsola kali"),
            commonKeywords = listOf("russian thistle", "tumbleweed"),
            severity = "Medium",
            removalAdvice = "Remove young succulent plants before spines harden and mature stems break off to roll across fields."
        ),
        InvasiveSpeciesInfo(
            commonName = "Himalayan Blackberry",
            scientificNames = listOf("rubus armeniacus", "rubus discolor"),
            commonKeywords = listOf("himalayan blackberry", "armenian blackberry"),
            severity = "High",
            removalAdvice = "Cut canes to the ground and dig out the woody root crowns; re-check for resprouts every 4-6 weeks."
        ),
        InvasiveSpeciesInfo(
            commonName = "Multiflora Rose",
            scientificNames = listOf("rosa multiflora"),
            commonKeywords = listOf("multiflora rose", "rambler rose"),
            severity = "High",
            removalAdvice = "Cut canes low and extract root crowns or repeatedly mow new shoots over multiple seasons."
        ),
        InvasiveSpeciesInfo(
            commonName = "Autumn Olive",
            scientificNames = listOf("elaeagnus umbellata"),
            commonKeywords = listOf("autumn olive"),
            severity = "High",
            removalAdvice = "Pull young saplings with roots intact; for mature shrubs, cut stumps flush and treat cut cambium to prevent resprouting."
        ),
        InvasiveSpeciesInfo(
            commonName = "Russian Olive",
            scientificNames = listOf("elaeagnus angustifolia"),
            commonKeywords = listOf("russian olive"),
            severity = "High",
            removalAdvice = "Pull seedlings with roots; cut mature trees flush and treat stumps immediately to stop vigorous root sprouting."
        ),
        InvasiveSpeciesInfo(
            commonName = "Amur Honeysuckle",
            scientificNames = listOf("lonicera maackii", "lonicera tatarica", "lonicera japonica"),
            commonKeywords = listOf("amur honeysuckle", "japanese honeysuckle", "bush honeysuckle"),
            severity = "High",
            removalAdvice = "Pull shallow-rooted shrubs when soil is moist or cut stems flush and treat stumps in autumn."
        ),
        InvasiveSpeciesInfo(
            commonName = "Common Buckthorn",
            scientificNames = listOf("rhamnus cathartica", "frangula alnus"),
            commonKeywords = listOf("common buckthorn", "glossy buckthorn"),
            severity = "High",
            removalAdvice = "Pull seedlings with a weed wrench; cut larger trunks and treat stumps to prevent vigorous coppicing."
        ),
        InvasiveSpeciesInfo(
            commonName = "Tree of Heaven",
            scientificNames = listOf("ailanthus altissima"),
            commonKeywords = listOf("tree of heaven", "ailanthus"),
            severity = "High",
            removalAdvice = "Do not simply cut down (triggers massive root suckering). Use targeted bark/hack-and-squirt treatment in late summer before felling."
        ),
        InvasiveSpeciesInfo(
            commonName = "Chinese Privet",
            scientificNames = listOf("ligustrum sinense", "ligustrum vulgare", "ligustrum lucidum"),
            commonKeywords = listOf("chinese privet", "european privet", "glossy privet", "privet"),
            severity = "High",
            removalAdvice = "Pull young saplings by the roots; cut larger shrubs at ground level and treat cut stumps immediately."
        ),
        InvasiveSpeciesInfo(
            commonName = "Burning Bush",
            scientificNames = listOf("euonymus alatus"),
            commonKeywords = listOf("burning bush", "winged euonymus", "winged burning bush"),
            severity = "Medium",
            removalAdvice = "Hand-pull seedlings and dig out shallow root systems before red berries are dispersed by birds."
        ),
        InvasiveSpeciesInfo(
            commonName = "Oriental Bittersweet",
            scientificNames = listOf("celastrus orbiculatus"),
            commonKeywords = listOf("oriental bittersweet", "asiatic bittersweet"),
            severity = "High",
            removalAdvice = "Cut climbing vines at waist height and ground level to save host trees; dig out orange roots or treat cut stems."
        ),
        InvasiveSpeciesInfo(
            commonName = "English Ivy",
            scientificNames = listOf("hedera helix"),
            commonKeywords = listOf("english ivy", "common ivy"),
            severity = "High",
            removalAdvice = "Cut a 2-foot gap in vines climbing tree trunks to kill upper growth; hand-pull ground runners from moist soil."
        ),
        InvasiveSpeciesInfo(
            commonName = "Porcelain Berry",
            scientificNames = listOf("ampelopsis brevipedunculata", "ampelopsis glandulosa"),
            commonKeywords = listOf("porcelain berry", "porcelainberry"),
            severity = "High",
            removalAdvice = "Pull young vines with roots; cut thick woody vines near the ground before speckled berries mature."
        ),
        InvasiveSpeciesInfo(
            commonName = "Callery Pear",
            scientificNames = listOf("pyrus calleryana"),
            commonKeywords = listOf("callery pear", "bradford pear"),
            severity = "High",
            removalAdvice = "Cut saplings and treat stumps promptly to prevent dense thorny thickets from resprouting."
        ),
        InvasiveSpeciesInfo(
            commonName = "Saltcedar / Tamarisk",
            scientificNames = listOf("tamarix ramosissima", "tamarix chinensis", "tamarix parviflora"),
            commonKeywords = listOf("saltcedar", "tamarisk"),
            severity = "High",
            removalAdvice = "Cut stems close to the ground and immediately treat the cut stump to stop deep-rooted resprouting."
        ),
        InvasiveSpeciesInfo(
            commonName = "Scotch Broom",
            scientificNames = listOf("cytisus scoparius"),
            commonKeywords = listOf("scotch broom"),
            severity = "High",
            removalAdvice = "Pull seedlings with a weed wrench when soil is damp; cut mature shrubs low during dry late summer before pods burst."
        ),
        InvasiveSpeciesInfo(
            commonName = "Common Reed (Phragmites)",
            scientificNames = listOf("phragmites australis"),
            commonKeywords = listOf("common reed", "phragmites"),
            severity = "High",
            removalAdvice = "Cut seed plumes before dispersal and follow up with repeated late-summer cutting or targeted management."
        ),
        InvasiveSpeciesInfo(
            commonName = "Japanese Stiltgrass",
            scientificNames = listOf("microstegium vimineum"),
            commonKeywords = listOf("japanese stiltgrass", "nepalese browntop"),
            severity = "High",
            removalAdvice = "Hand-pull shallow roots or mow very low in late summer just before flowering; do not mow too early."
        ),
        InvasiveSpeciesInfo(
            commonName = "Cogongrass",
            scientificNames = listOf("imperata cylindrica"),
            commonKeywords = listOf("cogongrass", "cogon grass"),
            severity = "High",
            removalAdvice = "Clean equipment thoroughly to avoid moving sharp rhizomes; repeated deep control is needed to eradicate mats."
        ),
        InvasiveSpeciesInfo(
            commonName = "Giant Reed",
            scientificNames = listOf("arundo donax"),
            commonKeywords = listOf("giant reed", "carrizo cane"),
            severity = "High",
            removalAdvice = "Cut canes and dig out or treat rhizome clumps; never leave stem fragments near waterways where they re-root."
        ),
        InvasiveSpeciesInfo(
            commonName = "Puncturevine",
            scientificNames = listOf("tribulus terrestris"),
            commonKeywords = listOf("puncturevine", "goathead", "caltrop"),
            severity = "High",
            removalAdvice = "Pull entire taproot and bag vines carefully so thorny burrs do not detach and re-seed the field."
        ),
        InvasiveSpeciesInfo(
            commonName = "Velvetleaf",
            scientificNames = listOf("abutilon theophrasti"),
            commonKeywords = listOf("velvetleaf", "indian mallow"),
            severity = "Medium",
            removalAdvice = "Pull or cultivate seedlings early; seeds remain viable in soil for decades once cup-shaped pods mature."
        ),
        InvasiveSpeciesInfo(
            commonName = "Common Cocklebur",
            scientificNames = listOf("xanthium strumarium"),
            commonKeywords = listOf("cocklebur", "rough cocklebur"),
            severity = "Medium",
            removalAdvice = "Remove before spiny burrs form (seedlings are toxic to livestock); pull or mow prior to flowering."
        ),
        InvasiveSpeciesInfo(
            commonName = "Barnyardgrass",
            scientificNames = listOf("echinochloa crus-galli"),
            commonKeywords = listOf("barnyardgrass", "barnyard grass", "cockspur grass"),
            severity = "Medium",
            removalAdvice = "Control seedlings early before tillering and dense seedhead emergence in moist crop rows."
        ),
        InvasiveSpeciesInfo(
            commonName = "Common Lambsquarters",
            scientificNames = listOf("chenopodium album"),
            commonKeywords = listOf("lambsquarters", "lamb's quarters", "goosefoot"),
            severity = "Low",
            removalAdvice = "Shallow-hoe or hand-pull before plants bolt and produce tens of thousands of long-lived seeds."
        ),
        InvasiveSpeciesInfo(
            commonName = "Common Dandelion",
            scientificNames = listOf("taraxacum officinale"),
            commonKeywords = listOf("dandelion"),
            severity = "Low",
            removalAdvice = "Remove deep taproot cleanly with a weeding fork before yellow flowers turn to wind-dispersed puffballs."
        ),
        InvasiveSpeciesInfo(
            commonName = "Yellow Flag Iris",
            scientificNames = listOf("iris pseudacorus"),
            commonKeywords = listOf("yellow flag iris", "yellow iris"),
            severity = "High",
            removalAdvice = "Wear gloves (sap is irritating). Dig out entire rhizome mat and bag seed pods to protect wetlands."
        ),
        InvasiveSpeciesInfo(
            commonName = "Water Hyacinth",
            scientificNames = listOf("pontederia crassipes", "eichhornia crassipes"),
            commonKeywords = listOf("water hyacinth"),
            severity = "High",
            removalAdvice = "Physically remove floating mats completely and compost far away from any pond or drainage ditch."
        ),
        InvasiveSpeciesInfo(
            commonName = "Kudzu / Mile-a-Minute Weed",
            scientificNames = listOf("persicaria perfoliata", "polygonum perfoliatum"),
            commonKeywords = listOf("mile-a-minute", "asiatic tearthumb"),
            severity = "High",
            removalAdvice = "Wear heavy gloves (barbed stems) and hand-pull vines before metallic-blue berries ripen in midsummer."
        )
    )

    fun match(scientificName: String, commonNames: List<String> = emptyList()): InvasiveSpeciesInfo? {
        val normSci = scientificName.trim().lowercase(Locale.US)
        if (normSci.isNotEmpty()) {
            val bySci = entries.firstOrNull { entry ->
                entry.scientificNames.any { sci ->
                    normSci == sci || normSci.startsWith("$sci ")
                }
            }
            if (bySci != null) return bySci
        }

        val normCommons = commonNames.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        if (normCommons.isNotEmpty()) {
            val byCommon = entries.firstOrNull { entry ->
                entry.commonKeywords.any { kw ->
                    normCommons.any { c -> c == kw || c.contains(kw) }
                }
            }
            if (byCommon != null) return byCommon
        }

        return null
    }
}
