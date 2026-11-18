package com.example.ai

import java.util.Locale

data class InvasiveSpeciesEntry(
    val commonName: String,
    val scientificNames: List<String>,
    val commonNameKeywords: List<String>,
    val severity: String,
    val removalAdvice: String
)

object InvasiveSpeciesCatalog {

    val entries: List<InvasiveSpeciesEntry> = listOf(
        InvasiveSpeciesEntry(
            commonName = "Canada Thistle",
            scientificNames = listOf("cirsium arvense"),
            commonNameKeywords = listOf("canada thistle", "creeping thistle", "field thistle"),
            severity = "High",
            removalAdvice = "Cut or mow repeatedly before flowering to starve creeping roots; bag seed heads and avoid tilling root fragments."
        ),
        InvasiveSpeciesEntry(
            commonName = "Kudzu",
            scientificNames = listOf("pueraria montana", "pueraria lobata"),
            commonNameKeywords = listOf("kudzu"),
            severity = "High",
            removalAdvice = "Cut vines at ground level and dig out or persistently exhaust the starchy root crowns across multiple seasons."
        ),
        InvasiveSpeciesEntry(
            commonName = "Giant Hogweed",
            scientificNames = listOf("heracleum mantegazzianum"),
            commonNameKeywords = listOf("giant hogweed"),
            severity = "High",
            removalAdvice = "CAUTION: Phototoxic sap causes severe burns. Wear full waterproof PPE and eye protection; sever taproot 15 cm below soil before seeding."
        ),
        InvasiveSpeciesEntry(
            commonName = "Poison Hemlock",
            scientificNames = listOf("conium maculatum"),
            commonNameKeywords = listOf("poison hemlock"),
            severity = "High",
            removalAdvice = "CAUTION: Highly toxic if ingested or handled bare-handed. Wear gloves, pull taproot when soil is moist, and bag securely—never burn."
        ),
        InvasiveSpeciesEntry(
            commonName = "Purple Loosestrife",
            scientificNames = listOf("lythrum salicaria"),
            commonNameKeywords = listOf("purple loosestrife"),
            severity = "High",
            removalAdvice = "Pull young plants with entire rootstock before flowers set seed; bag and dispose off-site to prevent wetland spread."
        ),
        InvasiveSpeciesEntry(
            commonName = "Japanese Knotweed",
            scientificNames = listOf("reynoutria japonica", "fallopia japonica", "polygonum cuspidatum"),
            commonNameKeywords = listOf("japanese knotweed"),
            severity = "High",
            removalAdvice = "Do not compost or scatter cut canes; repeatedly cut shoots to exhaust deep rhizomes or consult targeted local treatment guidelines."
        ),
        InvasiveSpeciesEntry(
            commonName = "Himalayan Blackberry",
            scientificNames = listOf("rubus armeniacus", "rubus discolor", "rubus bifrons"),
            commonNameKeywords = listOf("himalayan blackberry", "armenian blackberry"),
            severity = "High",
            removalAdvice = "Cut thorny canes back and dig out the woody root crowns; monitor for resprouts and reseed with native groundcover."
        ),
        InvasiveSpeciesEntry(
            commonName = "Garlic Mustard",
            scientificNames = listOf("alliaria petiolata"),
            commonNameKeywords = listOf("garlic mustard"),
            severity = "High",
            removalAdvice = "Hand-pull entire S-shaped taproot before seed pods mature; bag pulled plants because flowers can still ripen seeds after pulling."
        ),
        InvasiveSpeciesEntry(
            commonName = "Ragweed",
            scientificNames = listOf("ambrosia artemisiifolia", "ambrosia trifida"),
            commonNameKeywords = listOf("common ragweed", "giant ragweed", "ragweed"),
            severity = "Medium",
            removalAdvice = "Mow or pull plants in early summer before pollen release and seed set; maintain dense competitive cover crops."
        ),
        InvasiveSpeciesEntry(
            commonName = "Johnsongrass",
            scientificNames = listOf("sorghum halepense"),
            commonNameKeywords = listOf("johnsongrass", "johnson grass"),
            severity = "High",
            removalAdvice = "Dig out thick white rhizomes on small patches or mow frequently before seed head emergence to deplete root reserves."
        ),
        InvasiveSpeciesEntry(
            commonName = "Palmer Amaranth / Waterhemp",
            scientificNames = listOf("amaranthus palmeri", "amaranthus tuberculatus", "amaranthus rudis"),
            commonNameKeywords = listOf("palmer amaranth", "waterhemp", "carelessweed"),
            severity = "High",
            removalAdvice = "Hand-rogue and remove from field before seed formation; a single plant produces hundreds of thousands of seeds."
        ),
        InvasiveSpeciesEntry(
            commonName = "Multiflora Rose",
            scientificNames = listOf("rosa multiflora"),
            commonNameKeywords = listOf("multiflora rose"),
            severity = "High",
            removalAdvice = "Cut canes and grub out root crowns; follow up on resprouts every 4–6 weeks during the growing season."
        ),
        InvasiveSpeciesEntry(
            commonName = "Invasive Honeysuckle",
            scientificNames = listOf("lonicera maackii", "lonicera japonica", "lonicera tatarica", "lonicera morrowii"),
            commonNameKeywords = listOf("amur honeysuckle", "japanese honeysuckle", "bush honeysuckle", "tartarian honeysuckle"),
            severity = "High",
            removalAdvice = "Pull shallow-rooted seedlings when soil is damp; cut mature shrubs at base and remove root crown."
        ),
        InvasiveSpeciesEntry(
            commonName = "Tree of Heaven",
            scientificNames = listOf("ailanthus altissima"),
            commonNameKeywords = listOf("tree of heaven"),
            severity = "High",
            removalAdvice = "Avoid simple mechanical cutting alone (triggers heavy root suckering); hand-pull young seedlings with full root."
        ),
        InvasiveSpeciesEntry(
            commonName = "Leafy Spurge",
            scientificNames = listOf("euphorbia esula", "euphorbia virgata"),
            commonNameKeywords = listOf("leafy spurge"),
            severity = "High",
            removalAdvice = "Wear gloves (milky latex irritates skin). Mow before seed dispersal and track patch boundaries for multi-year control."
        ),
        InvasiveSpeciesEntry(
            commonName = "Spotted / Yellow Knapweed",
            scientificNames = listOf("centaurea stoebe", "centaurea maculosa", "centaurea solstitialis"),
            commonNameKeywords = listOf("spotted knapweed", "yellow starthistle", "star-thistle"),
            severity = "High",
            removalAdvice = "Wear gloves and pull entire taproot when soil is moist before flowering; bag flower heads."
        ),
        InvasiveSpeciesEntry(
            commonName = "Cheatgrass",
            scientificNames = listOf("bromus tectorum"),
            commonNameKeywords = listOf("cheatgrass", "downy brome"),
            severity = "Medium",
            removalAdvice = "Remove or mow early in spring before purplish seed heads mature and dry out."
        ),
        InvasiveSpeciesEntry(
            commonName = "Common Reed (Phragmites)",
            scientificNames = listOf("phragmites australis"),
            commonNameKeywords = listOf("common reed", "phragmites"),
            severity = "High",
            removalAdvice = "Cut stems below waterline or repeatedly in late summer; avoid spreading rhizome fragments on equipment."
        ),
        InvasiveSpeciesEntry(
            commonName = "Field Bindweed",
            scientificNames = listOf("convolvulus arvensis"),
            commonNameKeywords = listOf("field bindweed"),
            severity = "Medium",
            removalAdvice = "Repeatedly sever vines below the soil surface every 10–14 days and mulch heavily to starve deep roots."
        ),
        InvasiveSpeciesEntry(
            commonName = "Musk / Bull Thistle",
            scientificNames = listOf("carduus nutans", "cirsium vulgare"),
            commonNameKeywords = listOf("musk thistle", "nodding thistle", "bull thistle"),
            severity = "High",
            removalAdvice = "Sever the taproot 5–10 cm below the soil surface at rosette or bolting stage before purple flowers open."
        ),
        InvasiveSpeciesEntry(
            commonName = "Autumn Olive",
            scientificNames = listOf("elaeagnus umbellata"),
            commonNameKeywords = listOf("autumn olive"),
            severity = "Medium",
            removalAdvice = "Pull small saplings by the roots using a weed wrench; cut larger shrubs and monitor for basal sprouts."
        ),
        InvasiveSpeciesEntry(
            commonName = "Oriental Bittersweet",
            scientificNames = listOf("celastrus orbiculatus"),
            commonNameKeywords = listOf("oriental bittersweet", "asiatic bittersweet"),
            severity = "High",
            removalAdvice = "Cut climbing vines at eye level and ground level to save host trees; dig out orange roots and bag berries."
        ),
        InvasiveSpeciesEntry(
            commonName = "Japanese Stiltgrass",
            scientificNames = listOf("microstegium vimineum"),
            commonNameKeywords = listOf("japanese stiltgrass", "nepalese browntop"),
            severity = "Medium",
            removalAdvice = "Hand-pull shallow roots or mow very low in late summer just before seed production."
        ),
        InvasiveSpeciesEntry(
            commonName = "Velvetleaf",
            scientificNames = listOf("abutilon theophrasti"),
            commonNameKeywords = listOf("velvetleaf"),
            severity = "Medium",
            removalAdvice = "Pull or hoe seedlings early before seed pods form; seeds can remain viable in soil for decades."
        ),
        InvasiveSpeciesEntry(
            commonName = "Common Cocklebur",
            scientificNames = listOf("xanthium strumarium"),
            commonNameKeywords = listOf("cocklebur"),
            severity = "Medium",
            removalAdvice = "Pull or cultivate young plants before spiny burs develop; seedlings are toxic to livestock."
        ),
        InvasiveSpeciesEntry(
            commonName = "Jimsonweed",
            scientificNames = listOf("datura stramonium"),
            commonNameKeywords = listOf("jimsonweed", "thorn apple"),
            severity = "Medium",
            removalAdvice = "Wear gloves (all plant parts are toxic). Pull plants before spiny seed capsules mature."
        ),
        InvasiveSpeciesEntry(
            commonName = "Kochia",
            scientificNames = listOf("bassia scoparia", "kochia scoparia"),
            commonNameKeywords = listOf("kochia", "burningbush"),
            severity = "Medium",
            removalAdvice = "Remove before autumn tumbleweed detachment to prevent wide windborne seed dispersal."
        ),
        InvasiveSpeciesEntry(
            commonName = "Giant / Green Foxtail",
            scientificNames = listOf("setaria faberi", "setaria viridis"),
            commonNameKeywords = listOf("giant foxtail", "green foxtail"),
            severity = "Low",
            removalAdvice = "Cultivate or pull young annual grass tufts prior to seed head maturation."
        ),
        InvasiveSpeciesEntry(
            commonName = "Lamb's Quarters",
            scientificNames = listOf("chenopodium album"),
            commonNameKeywords = listOf("lamb's quarters", "lambsquarters", "fat hen"),
            severity = "Low",
            removalAdvice = "Pull or hoe while young and tender before tall flower spikes produce seed."
        ),
        InvasiveSpeciesEntry(
            commonName = "Horsenettle",
            scientificNames = listOf("solanum carolinense"),
            commonNameKeywords = listOf("horsenettle", "carolina horsenettle"),
            severity = "Medium",
            removalAdvice = "Wear thick gloves for spines; mow repeatedly before yellow berries form and avoid spreading root pieces."
        ),
        InvasiveSpeciesEntry(
            commonName = "Water Hyacinth",
            scientificNames = listOf("pontederia crassipes", "eichhornia crassipes"),
            commonNameKeywords = listOf("water hyacinth"),
            severity = "High",
            removalAdvice = "Physically harvest floating mats from ponds/ditches and dry thoroughly well away from waterways."
        )
    )

    fun match(scientificName: String, commonNames: List<String> = emptyList()): InvasiveSpeciesEntry? {
        val sciLower = scientificName.trim().lowercase(Locale.US)
        val commonLowerList = commonNames.map { it.trim().lowercase(Locale.US) }

        if (sciLower.isNotBlank()) {
            val sciMatch = entries.firstOrNull { entry ->
                entry.scientificNames.any { knownSci ->
                    sciLower == knownSci || sciLower.startsWith("$knownSci ")
                }
            }
            if (sciMatch != null) return sciMatch
        }

        if (commonLowerList.isNotEmpty()) {
            return entries.firstOrNull { entry ->
                entry.commonNameKeywords.any { keyword ->
                    commonLowerList.any { common -> common.contains(keyword) }
                }
            }
        }
        return null
    }
}
