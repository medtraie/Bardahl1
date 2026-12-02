package com.bardahl.maroc.util

import com.bardahl.maroc.domain.model.*

data class CandidatePromo(
    val promo: Promotion,
    val targetKey: String,
    val targetDisplay: String,
    val currentConditionValue: Double,
    val threshold: Double,
    val appliedTier: PromotionTier?,
    val discountPercent: Double,
    val freeQuantity: Int,
    val voucherAmount: Double,
    val unitPrice: Double? = null,
    val applicableIndices: List<Int>
)

data class PromotionConflict(
    val targetKey: String,
    val targetDisplay: String,
    val options: List<CandidatePromo>
)

data class SelectedPromoStatus(
    val promo: Promotion,
    val isReached: Boolean,
    val currentValue: Double,
    val threshold: Double,
    val missingValue: Double,
    val unitLabel: String,
    val targetLabel: String
)

data class PromotionResult(
    val appliedPromotions: List<AppliedPromotionInfo> = emptyList(),
    val candidatePromos: List<CandidatePromo> = emptyList(),
    val conflicts: List<PromotionConflict> = emptyList(),
    val lineDiscounts: Map<Int, Double> = emptyMap(),
    val appliedUnitPrices: Map<Int, Double> = emptyMap(),
    val totalDiscountFromPromos: Double = 0.0,
    val freeItems: List<OrderItem> = emptyList(),
    val voucherDiscount: Double = 0.0,
    val selectedPromoStatus: SelectedPromoStatus? = null
)

object PromotionEngine {

    fun getTargetFamilyList(promo: Promotion): List<String> {
        if (promo.targetFamilies.isNotEmpty()) return promo.targetFamilies
        val raw = promo.targetFamily ?: return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun normalizeFamily(raw: String?): String {
        if (raw.isNullOrBlank()) return "AUTRES"
        val u = raw.uppercase().trim()
        return when {
            u.contains("FA0012") || u.contains("A0000000-0000-0000-0000-000000000002") || u.contains("GRAISSE") || u.contains("IND_GRAISSE") || (u.contains("IND") && !u.contains("AEROSOL")) -> "IND_GRAISSES"
            u.contains("FA0014") || u.contains("FA0015") || u.contains("FA0016") || u.contains("1FC40C43-AB74-41BC-919E-2268B742CB9A") || u.contains("ADDITIF") || u.contains("TRAITEMENT") || u.contains("SUMOLUB") -> "ADDITIFS"
            u.contains("FA0027") || u.contains("FA0028") || u.contains("FA0029") || u.contains("A0000000-0000-0000-0000-000000000001") || u.contains("LUB_AUTO") || u.contains("HUILE") || u.contains("AUTO") || u.contains("LUBRIFIANT") -> "LUB_AUTO"
            u.contains("FA0020") || u.contains("A0000000-0000-0000-0000-000000000003") || u.contains("IND_AEROSOL") || u.contains("AEROSOL") || u.contains("NETTOYANT") || u.contains("DEGRIPPANT") -> "IND_AEROSOLS"
            u.contains("FA0021") || u.contains("A0000000-0000-0000-0000-000000000005") || u.contains("A0000000-0000-0000-0000-000000000006") || u.contains("FLUIDE") || u.contains("LR") || u.contains("REFROIDISSEMENT") -> "FLUIDES_LR"
            u.contains("98A08F5A-C31B-496D-AD6B-44FD676B38AE") || u.contains("MOTO") -> "LUBRIFIANTS_MOTO"
            u.contains("397C5A02-FA1A-49F8-A05A-757AFAA00D01") || u.contains("LAVE") -> "LAVE_GLACE"
            else -> u
        }
    }

    val defaultPromotions: List<Promotion> = listOf(
        Promotion(
            id = "promo_1",
            name = "Offre Volume Additifs (5% dès 2 cartons)",
            description = "À partir de 2 cartons achetés dans la famille Additifs -> 5% de remise sur la famille.",
            type = PromotionType.TYPE_1,
            targetType = PromoTargetType.FAMILY,
            targetFamily = "ADDITIFS",
            threshold = 2.0,
            discountPercent = 5.0
        ),
        Promotion(
            id = "promo_2a",
            name = "Promo XTRA 10W40 (5% + 1 Offert Dès 4 Cartons)",
            description = "Dès 4 cartons de XTRA 10W40 -> 5% remise + 1 carton gratuit identique.",
            type = PromotionType.TYPE_2,
            targetType = PromoTargetType.PRODUCT,
            targetProductRef = "34131",
            targetProductName = "Bardahl XTRA 10W40 1L",
            threshold = 4.0,
            discountPercent = 5.0,
            freeItemType = FreeItemType.SAME_PRODUCT,
            freeQuantity = 1
        ),
        Promotion(
            id = "promo_2b",
            name = "Offre Lubrifiants (5% + 2 Plasma Booster Dès 3 Cartons)",
            description = "Dès 3 cartons de Lubrifiants Auto -> 5% remise + 2 cartons Plasma Booster offerts.",
            type = PromotionType.TYPE_2,
            targetType = PromoTargetType.FAMILY,
            targetFamily = "LUBRIFIANTS AUTO",
            threshold = 3.0,
            discountPercent = 5.0,
            freeItemType = FreeItemType.DIFFERENT_PRODUCT,
            freeProductRef = "2530B",
            freeProductName = "PLASMA OIL BOOSTER (2530B)",
            freeQuantity = 2
        ),
        Promotion(
            id = "promo_tiers",
            name = "Paliers Progressifs Graisses (2/5/10 cartons)",
            description = "Paliers exclusifs : 2 cartons = 5% + 1 | 5 cartons = 7% + 2 | 10 cartons = 10% + 3 offerts.",
            type = PromotionType.TYPE_2,
            targetType = PromoTargetType.FAMILY,
            targetFamily = "GRAISSES",
            threshold = 2.0,
            freeItemType = FreeItemType.SAME_PRODUCT,
            tiers = listOf(
                PromotionTier(threshold = 2, discountPercent = 5.0, freeQuantity = 1),
                PromotionTier(threshold = 5, discountPercent = 7.0, freeQuantity = 2),
                PromotionTier(threshold = 10, discountPercent = 10.0, freeQuantity = 3)
            )
        ),
        Promotion(
            id = "promo_3",
            name = "Pack Atelier Pro (5% + Bon d'Achat 100 DH Dès 1 Carton)",
            description = "Dès 1 carton Produits Atelier -> 5% remise + 100 DH déduit immédiatement.",
            type = PromotionType.TYPE_3,
            targetType = PromoTargetType.FAMILY,
            targetFamily = "PRODUITS ATELIER",
            threshold = 1.0,
            discountPercent = 5.0,
            voucherAmount = 100.0
        ),
        Promotion(
            id = "promo_4",
            name = "Challenge CA Additifs (Dès 5 000 DH)",
            description = "Dès 5 000 DH d'achat dans la famille Additifs -> 5% de remise sur toute la famille.",
            type = PromotionType.TYPE_4,
            targetType = PromoTargetType.FAMILY,
            targetFamily = "ADDITIFS",
            threshold = 5000.0,
            discountPercent = 5.0
        ),
        Promotion(
            id = "promo_5",
            name = "Tarif Dégressif Cartons (Prix Vente Spécial)",
            description = "1-10 ctns: 260 DH | 11-20 ctns: 200 DH | 21+ ctns: 160 DH",
            type = PromotionType.TYPE_5,
            targetType = PromoTargetType.PRODUCT,
            targetProductRef = "34131",
            targetProductName = "Bardahl XTRA 10W40 1L",
            threshold = 1.0,
            hasTiers = true,
            tiers = listOf(
                PromotionTier(threshold = 1, min = 1.0, max = 10.0, unitPrice = 260.0),
                PromotionTier(threshold = 11, min = 11.0, max = 20.0, unitPrice = 200.0),
                PromotionTier(threshold = 21, min = 21.0, max = null, unitPrice = 160.0)
            )
        )
    )

    private fun tierMin(tier: PromotionTier): Double =
        if (tier.min > 0.0) tier.min else tier.threshold.toDouble()

    private fun isTierActive(tier: PromotionTier, type: PromotionType): Boolean =
        tier.discountPercent > 0.0 ||
            tier.freeQuantity > 0 ||
            tier.freeGifts.isNotEmpty() ||
            tier.voucherAmount > 0.0 ||
            (type == PromotionType.TYPE_5 && (tier.unitPrice ?: 0.0) > 0.0)

    private fun matchTier(tiers: List<PromotionTier>, currentVal: Double): PromotionTier? {
        if (tiers.isEmpty()) return null
        val sorted = tiers.sortedBy { tierMin(it) }
        val exact = sorted.firstOrNull { t ->
            val minV = tierMin(t)
            currentVal >= minV && (t.max == null || currentVal <= t.max)
        }
        if (exact != null) return exact
        return sorted.lastOrNull { currentVal >= tierMin(it) }
    }

    fun evaluatePromotions(
        items: List<OrderItem>,
        allProducts: List<Product>,
        promotions: List<Promotion> = defaultPromotions,
        selectedChoices: Map<String, String> = emptyMap(),
        selectedPromoId: String? = "AUTO"
    ): PromotionResult {
        if (items.isEmpty() || promotions.isEmpty() || selectedPromoId == "NONE") return PromotionResult()

        // Index products by ID, Ref, Code
        val productMap = mutableMapOf<String, Product>()
        allProducts.forEach { p ->
            productMap[p.id] = p
            productMap[p.reference] = p
            productMap[p.code] = p
        }

        // Aggregate by Family and by Product
        data class ItemStat(var totalCartons: Int = 0, var totalAmountTtc: Double = 0.0, val indices: MutableList<Int> = mutableListOf())
        val familyStats = mutableMapOf<String, ItemStat>()
        val productStats = mutableMapOf<String, ItemStat>()

        items.forEachIndexed { idx, item ->
            val qty = item.quantity
            val lineTotal = item.unitPriceTtc * qty
            val meta = productMap[item.productId] ?: productMap[item.productReference]
            val upb = meta?.unitsPerBox ?: (if (item.unitsPerBox > 0) item.unitsPerBox else 12)
            val eligibleCartons = qty / upb
            val rawFamily = (meta?.categoryId ?: "AUTRES").uppercase()
            val normFamily = normalizeFamily(rawFamily)

            val fKeys = setOf(rawFamily, normFamily).filter { it.isNotBlank() }
            fKeys.forEach { fKey ->
                val fStat = familyStats.getOrPut(fKey) { ItemStat() }
                fStat.totalCartons += eligibleCartons
                fStat.totalAmountTtc += lineTotal
                fStat.indices.add(idx)
            }

            val pKey = item.productId.ifEmpty { item.productReference }
            val pStat = productStats.getOrPut(pKey) { ItemStat() }
            pStat.totalCartons += eligibleCartons
            pStat.totalAmountTtc += lineTotal
            pStat.indices.add(idx)

            if (item.productReference.isNotEmpty() && item.productReference != pKey) {
                val refStat = productStats.getOrPut(item.productReference) { ItemStat() }
                refStat.totalCartons += eligibleCartons
                refStat.totalAmountTtc += lineTotal
                refStat.indices.add(idx)
            }
        }

        // Calculate selected promo status if a specific promo is chosen
        var selectedPromoStatus: SelectedPromoStatus? = null
        if (!selectedPromoId.isNullOrBlank() && selectedPromoId != "AUTO") {
            val chosen = promotions.find { it.id == selectedPromoId }
            if (chosen != null) {
                val currentVal = if (chosen.targetType == PromoTargetType.FAMILY) {
                    val famList = getTargetFamilyList(chosen).map { it.trim().lowercase() }
                    var sumCartons = 0
                    var sumAmount = 0.0
                    items.forEach { itm ->
                        val meta = productMap[itm.productId] ?: productMap[itm.productReference]
                        val cat = meta?.categoryId ?: "FA0015"
                        val famObj = BardahlFamilies.resolve(cat)
                        val itemFamTokens = listOf(
                            cat.lowercase(),
                            famObj.code.lowercase(),
                            famObj.label.lowercase(),
                            normalizeFamily(cat).lowercase(),
                            normalizeFamily(famObj.label).lowercase()
                        )
                        val isFamMatch = famList.any { tf ->
                            val ntf = normalizeFamily(tf).lowercase()
                            itemFamTokens.any { tok -> tok == tf || tok == ntf || tok.contains(tf) || tf.contains(tok) }
                        }
                        if (isFamMatch) {
                            val upb = meta?.unitsPerBox ?: (if (itm.unitsPerBox > 0) itm.unitsPerBox else 12)
                            sumCartons += itm.quantity / upb
                            sumAmount += itm.unitPriceTtc * itm.quantity
                        }
                    }
                    if (chosen.type == PromotionType.TYPE_4) sumAmount else sumCartons.toDouble()
                } else {
                    val targetRefs = (chosen.targetProductRefs + listOfNotNull(chosen.targetProductRef, chosen.targetProductId))
                        .map { it.trim().lowercase() }
                        .filter { it.isNotBlank() }
                    var sumCartons = 0
                    items.forEach { itm ->
                        val meta = productMap[itm.productId] ?: productMap[itm.productReference]
                        val itemKeys = listOfNotNull(itm.productId, itm.productReference, meta?.id, meta?.reference, meta?.code)
                            .map { it.trim().lowercase() }
                        val matchesRef = targetRefs.any { it in itemKeys }
                        val matchesName = !chosen.targetProductName.isNullOrBlank() && 
                            (itm.productName.contains(chosen.targetProductName!!, ignoreCase = true) || (meta != null && meta.name.contains(chosen.targetProductName!!, ignoreCase = true)))
                        if (matchesRef || matchesName) {
                            val upb = meta?.unitsPerBox ?: (if (itm.unitsPerBox > 0) itm.unitsPerBox else 12)
                            sumCartons += itm.quantity / upb
                        }
                    }
                    sumCartons.toDouble()
                }

                val minThreshold = if (chosen.tiers.isNotEmpty()) {
                    val validTiers = chosen.tiers.filter { isTierActive(it, chosen.type) }
                    if (validTiers.isNotEmpty()) validTiers.minOf { tierMin(it) } else chosen.tiers.minOf { tierMin(it) }
                } else {
                    chosen.threshold
                }

                val isReached = currentVal >= minThreshold
                val missingVal = maxOf(0.0, minThreshold - currentVal)
                val unitLabel = if (chosen.type == PromotionType.TYPE_4) "DH TTC" else "carton(s)"
                val famList = getTargetFamilyList(chosen)
                val targetLabel = if (chosen.targetType == PromoTargetType.FAMILY) {
                    if (famList.size > 1) "les gammes ${famList.joinToString(", ")}" else "la gamme ${famList.firstOrNull() ?: chosen.targetFamily ?: ""}"
                } else (chosen.targetProductName ?: chosen.targetProductRef ?: "ce produit")

                selectedPromoStatus = SelectedPromoStatus(
                    promo = chosen,
                    isReached = isReached,
                    currentValue = currentVal,
                    threshold = minThreshold,
                    missingValue = missingVal,
                    unitLabel = unitLabel,
                    targetLabel = targetLabel
                )
            }
        }

        // Find candidate eligible promotions
        val candidates = mutableListOf<CandidatePromo>()
        val activePromos = promotions.filter { it.isActive }
        val promosToEvaluate = if (!selectedPromoId.isNullOrBlank() && selectedPromoId != "AUTO") {
            activePromos.filter { it.id == selectedPromoId }
        } else {
            activePromos
        }

        promosToEvaluate.forEach { promo ->
            var isEligible = false
            var currentVal = 0.0
            var applicableIndices = emptyList<Int>()
            var appliedTier: PromotionTier? = null

            if (promo.targetType == PromoTargetType.FAMILY) {
                val famList = getTargetFamilyList(promo).map { it.trim().lowercase() }
                var aggCartons = 0
                var aggAmount = 0.0
                val distinctIndices = mutableListOf<Int>()
                items.forEachIndexed { idx, itm ->
                    val meta = productMap[itm.productId] ?: productMap[itm.productReference]
                    val cat = meta?.categoryId ?: "FA0015"
                    val famObj = BardahlFamilies.resolve(cat)
                    val itemFamTokens = listOf(
                        cat.lowercase(),
                        famObj.code.lowercase(),
                        famObj.label.lowercase(),
                        normalizeFamily(cat).lowercase(),
                        normalizeFamily(famObj.label).lowercase()
                    )
                    val isFamMatch = famList.any { tf ->
                        val ntf = normalizeFamily(tf).lowercase()
                        itemFamTokens.any { tok -> tok == tf || tok == ntf || tok.contains(tf) || tf.contains(tok) }
                    }
                    if (isFamMatch) {
                        val upb = meta?.unitsPerBox ?: (if (itm.unitsPerBox > 0) itm.unitsPerBox else 12)
                        aggCartons += itm.quantity / upb
                        aggAmount += itm.unitPriceTtc * itm.quantity
                        distinctIndices.add(idx)
                    }
                }

                if (distinctIndices.isNotEmpty()) {
                    if (promo.type == PromotionType.TYPE_4) {
                        currentVal = aggAmount
                        if (promo.tiers.isNotEmpty()) {
                            val matched = matchTier(promo.tiers, currentVal)
                            if (matched != null && isTierActive(matched, promo.type)) {
                                isEligible = true
                                appliedTier = matched
                                applicableIndices = distinctIndices
                            }
                        } else if (currentVal >= promo.threshold) {
                            isEligible = true
                            applicableIndices = distinctIndices
                        }
                    } else {
                        currentVal = aggCartons.toDouble()
                        if (promo.tiers.isNotEmpty()) {
                            val matched = matchTier(promo.tiers, currentVal)
                            if (matched != null && isTierActive(matched, promo.type)) {
                                isEligible = true
                                appliedTier = matched
                                applicableIndices = distinctIndices
                            }
                        } else if (currentVal >= promo.threshold && (promo.type != PromotionType.TYPE_5 || (promo.unitPrice ?: 0.0) > 0.0)) {
                            isEligible = true
                            applicableIndices = distinctIndices
                        }
                    }
                }
            } else {
                val targetRefs = (promo.targetProductRefs + listOfNotNull(promo.targetProductRef, promo.targetProductId))
                    .map { it.trim().lowercase() }
                    .filter { it.isNotBlank() }
                var aggCartons = 0
                val distinctIndices = mutableListOf<Int>()
                items.forEachIndexed { idx, itm ->
                    val meta = productMap[itm.productId] ?: productMap[itm.productReference]
                    val itemKeys = listOfNotNull(itm.productId, itm.productReference, meta?.id, meta?.reference, meta?.code)
                        .map { it.trim().lowercase() }
                    val matchesRef = targetRefs.any { it in itemKeys }
                    val matchesName = !promo.targetProductName.isNullOrBlank() && 
                        (itm.productName.contains(promo.targetProductName!!, ignoreCase = true) || (meta != null && meta.name.contains(promo.targetProductName!!, ignoreCase = true)))
                    if (matchesRef || matchesName) {
                        val upb = meta?.unitsPerBox ?: (if (itm.unitsPerBox > 0) itm.unitsPerBox else 12)
                        aggCartons += itm.quantity / upb
                        distinctIndices.add(idx)
                    }
                }

                if (distinctIndices.isNotEmpty()) {
                    currentVal = aggCartons.toDouble()
                    if (promo.tiers.isNotEmpty()) {
                        val matched = matchTier(promo.tiers, currentVal)
                        if (matched != null && isTierActive(matched, promo.type)) {
                            isEligible = true
                            appliedTier = matched
                            applicableIndices = distinctIndices
                        }
                    } else if (currentVal >= promo.threshold && (promo.type != PromotionType.TYPE_5 || (promo.unitPrice ?: 0.0) > 0.0)) {
                        isEligible = true
                        applicableIndices = distinctIndices
                    }
                }
            }

            if (isEligible) {
                val effDiscount = if (promo.type == PromotionType.TYPE_5) 0.0 else (appliedTier?.discountPercent ?: promo.discountPercent)
                val effFreeQty = if (promo.type == PromotionType.TYPE_5) 0 else (appliedTier?.freeQuantity ?: promo.freeQuantity)
                val effVoucher = if (promo.type == PromotionType.TYPE_5) 0.0 else promo.voucherAmount
                val effUnitPrice = if (promo.type == PromotionType.TYPE_5) (appliedTier?.unitPrice ?: promo.unitPrice) else null
                val famList = if (promo.targetType == PromoTargetType.FAMILY) getTargetFamilyList(promo) else emptyList()
                val targetKey = if (promo.targetType == PromoTargetType.FAMILY) "FAM_${famList.sorted().joinToString("_") { it.uppercase() }}" else "PROD_${promo.targetProductRef ?: promo.targetProductId}"
                val targetDisplay = if (promo.targetType == PromoTargetType.FAMILY) {
                    if (famList.size > 1) "Familles ${famList.joinToString(", ")}" else "Famille ${famList.firstOrNull() ?: promo.targetFamily ?: ""}"
                } else (promo.targetProductName ?: promo.targetProductRef ?: "Produit")

                candidates.add(
                    CandidatePromo(
                        promo = promo,
                        targetKey = targetKey,
                        targetDisplay = targetDisplay,
                        currentConditionValue = currentVal,
                        threshold = appliedTier?.let { tierMin(it) } ?: promo.threshold,
                        appliedTier = appliedTier,
                        discountPercent = effDiscount,
                        freeQuantity = effFreeQty,
                        voucherAmount = effVoucher,
                        unitPrice = effUnitPrice,
                        applicableIndices = applicableIndices
                    )
                )
            }
        }

        // Non-Cumul & Conflicts (Section 10 & 16 + PROMO-MOB-01)
        // Regrouper aussi les promotions concurrentes qui ciblent le même article (ex: une promo Famille + une promo Produit sur la réf 1032)
        val conflicts = mutableListOf<PromotionConflict>()
        val retained = mutableListOf<CandidatePromo>()

        fun promoScore(cp: CandidatePromo): Double =
            cp.discountPercent + (cp.freeQuantity * 5.0) + (cp.voucherAmount / 20.0) +
                (if (cp.promo.type == PromotionType.TYPE_5 && (cp.unitPrice ?: 0.0) > 0.0) 15.0 else 0.0)

        // Construire des composantes connexes de promotions qui partagent un targetKey OU au moins un indice produit
        val visited = BooleanArray(candidates.size)
        for (i in candidates.indices) {
            if (visited[i]) continue
            val group = mutableListOf<CandidatePromo>()
            val queue = ArrayDeque<Int>()
            queue.add(i)
            visited[i] = true
            while (queue.isNotEmpty()) {
                val curIdx = queue.removeFirst()
                val cur = candidates[curIdx]
                group.add(cur)
                for (j in candidates.indices) {
                    if (visited[j]) continue
                    val other = candidates[j]
                    val sharesTarget = cur.targetKey == other.targetKey
                    val sharesItem = cur.applicableIndices.any { it in other.applicableIndices }
                    if (sharesTarget || sharesItem) {
                        visited[j] = true
                        queue.add(j)
                    }
                }
            }

            if (group.size == 1) {
                retained.add(group.first())
            } else {
                val conflictKey = group.map { it.targetKey }.distinct().sorted().joinToString("|")
                val conflictDisplay = group.map { it.targetDisplay }.distinct().joinToString(" / ")
                conflicts.add(PromotionConflict(conflictKey, conflictDisplay, group))
                val chosenId = group.firstNotNullOfOrNull { selectedChoices[it.targetKey] } ?: selectedChoices[conflictKey]
                val chosen = group.firstOrNull { it.promo.id == chosenId }
                if (chosen != null) {
                    retained.add(chosen)
                } else {
                    // Sélectionner uniquement la meilleure offre (non cumulée)
                    val sorted = group.sortedByDescending { promoScore(it) }
                    retained.add(sorted.first())
                }
            }
        }

        // Calculate Advantages
        val lineDiscounts = mutableMapOf<Int, Double>()
        val appliedUnitPrices = mutableMapOf<Int, Double>()
        var totalDiscountFromPromos = 0.0
        val freeItems = mutableListOf<OrderItem>()
        var voucherDiscount = 0.0
        val appliedPromotions = mutableListOf<AppliedPromotionInfo>()

        retained.forEach { cp ->
            // A. Discount %
            if (cp.discountPercent > 0.0) {
                cp.applicableIndices.forEach { idx ->
                    val cur = lineDiscounts[idx] ?: 0.0
                    lineDiscounts[idx] = maxOf(cur, cp.discountPercent)
                }
            }

            // B. Free Gift items
            var giftSummary: String? = null
            val hasTierGifts = (cp.appliedTier?.freeGifts?.isNotEmpty() == true)
            if (cp.promo.type == PromotionType.TYPE_2 && (cp.freeQuantity > 0 || hasTierGifts)) {
                if (cp.promo.freeItemType == FreeItemType.SAME_PRODUCT) {
                    val srcItem = if (cp.applicableIndices.isNotEmpty()) items[cp.applicableIndices.first()] else null
                    if (srcItem != null && cp.freeQuantity > 0) {
                        val upb = productMap[srcItem.productId]?.unitsPerBox ?: (if (srcItem.unitsPerBox > 0) srcItem.unitsPerBox else 12)
                        val freeUnits = cp.freeQuantity * upb
                        freeItems.add(
                            OrderItem(
                                productId = srcItem.productId,
                                productName = srcItem.productName,
                                productReference = srcItem.productReference,
                                quantity = 0,
                                freeQuantity = freeUnits,
                                unitPriceTtc = 0.0,
                                unitsPerBox = upb,
                                promoTag = "Cadeau: ${cp.promo.name}"
                            )
                        )
                        giftSummary = "${cp.freeQuantity} carton(s) gratuit(s) de ${srcItem.productName} ($freeUnits un.)"
                    }
                } else {
                    // NEW-05: Cadeaux spécifiques au palier atteint (max 3 références, quantité indépendante par référence)
                    val tierGifts = cp.appliedTier?.freeGifts?.take(3) ?: emptyList()
                    if (tierGifts.isNotEmpty()) {
                        val names = mutableListOf<String>()
                        tierGifts.forEach { tg ->
                            val giftMeta = productMap[tg.ref] ?: allProducts.find { it.reference.equals(tg.ref, ignoreCase = true) || it.id == tg.ref || it.code.equals(tg.ref, ignoreCase = true) }
                            val giftRef = giftMeta?.reference ?: tg.ref
                            val giftName = giftMeta?.name ?: tg.name.ifBlank { giftRef }
                            val upb = giftMeta?.unitsPerBox ?: 12
                            val indQty = maxOf(1, tg.qty)
                            val freeUnits = indQty * upb
                            names.add("${indQty} ctn de $giftName")
                            freeItems.add(
                                OrderItem(
                                    productId = giftMeta?.id ?: tg.ref,
                                    productName = giftName,
                                    productReference = giftRef,
                                    quantity = 0,
                                    freeQuantity = freeUnits,
                                    unitPriceTtc = 0.0,
                                    unitsPerBox = upb,
                                    promoTag = "Cadeau: ${cp.promo.name}"
                                )
                            )
                        }
                        giftSummary = "Cadeaux palier (${cp.threshold.toInt()}+) : ${names.joinToString(" + ")}"
                    } else {
                        val giftRefs = if (cp.promo.freeProductRefs.isNotEmpty()) {
                            cp.promo.freeProductRefs.take(3)
                        } else {
                            listOfNotNull(cp.promo.freeProductRef ?: cp.promo.freeProductId).take(3)
                        }

                        if (giftRefs.isNotEmpty()) {
                            val names = mutableListOf<String>()
                            giftRefs.forEach { gRef ->
                                val giftMeta = productMap[gRef] ?: allProducts.find { it.reference.equals(gRef, ignoreCase = true) || it.id == gRef || it.code.equals(gRef, ignoreCase = true) }
                                val giftRef = giftMeta?.reference ?: gRef
                                val giftName = giftMeta?.name ?: cp.promo.freeProductName ?: giftRef
                                val upb = giftMeta?.unitsPerBox ?: 12
                                val indQty = cp.promo.freeProductQuantities[gRef]
                                    ?: cp.promo.freeProductQuantities[giftRef]
                                    ?: (if (cp.freeQuantity > 0) cp.freeQuantity else 1)
                                val freeUnits = indQty * upb
                                names.add("${indQty} ctn de $giftName")
                                freeItems.add(
                                    OrderItem(
                                        productId = giftMeta?.id ?: gRef,
                                        productName = giftName,
                                        productReference = giftRef,
                                        quantity = 0,
                                        freeQuantity = freeUnits,
                                        unitPriceTtc = 0.0,
                                        unitsPerBox = upb,
                                        promoTag = "Cadeau: ${cp.promo.name}"
                                    )
                                )
                            }
                            giftSummary = "Cadeaux offerts : ${names.joinToString(" + ")}"
                        }
                    }
                }
            }

            // C. Voucher
            if (cp.voucherAmount > 0.0 && cp.promo.type == PromotionType.TYPE_3) {
                voucherDiscount += cp.voucherAmount
            }

            // D. Prix de Vente Dégressif (Type 5)
            if (cp.promo.type == PromotionType.TYPE_5 && (cp.unitPrice ?: 0.0) > 0.0) {
                val newPrice = cp.unitPrice!!
                cp.applicableIndices.forEach { idx ->
                    appliedUnitPrices[idx] = newPrice
                    val item = items[idx]
                    if (item.unitPriceTtc > newPrice) {
                        val unitDiff = item.unitPriceTtc - newPrice
                        val discPct = (unitDiff / item.unitPriceTtc) * 100.0
                        val cur = lineDiscounts[idx] ?: 0.0
                        lineDiscounts[idx] = maxOf(cur, discPct)
                    }
                }
                giftSummary = "Prix dégressif appliqué : %.2f DH TTC / un.".format(newPrice)
            }

            val conditionReachedText = if (cp.promo.type == PromotionType.TYPE_4) {
                "%.2f DH (Seuil : %.2f DH)".format(cp.currentConditionValue, cp.threshold)
            } else {
                "${cp.currentConditionValue.toInt()} carton(s) (Seuil : ${cp.threshold.toInt()} cartons)"
            }

            appliedPromotions.add(
                AppliedPromotionInfo(
                    promoId = cp.promo.id,
                    name = cp.promo.name,
                    type = cp.promo.type,
                    targetDisplay = cp.targetDisplay,
                    conditionReached = conditionReachedText,
                    discountPercent = cp.discountPercent,
                    giftSummary = giftSummary,
                    freeQuantity = cp.freeQuantity,
                    voucherAmount = cp.voucherAmount,
                    unitPrice = cp.unitPrice
                )
            )
        }

        // Calculer le montant total des remises promo sans doublon à partir de lineDiscounts / appliedUnitPrices
        lineDiscounts.forEach { (idx, pct) ->
            val item = items.getOrNull(idx) ?: return@forEach
            val degPrice = appliedUnitPrices[idx]
            totalDiscountFromPromos += if (degPrice != null && item.unitPriceTtc > degPrice) {
                (item.unitPriceTtc - degPrice) * item.quantity
            } else {
                (item.unitPriceTtc * item.quantity) * (pct / 100.0)
            }
        }

        return PromotionResult(
            appliedPromotions = appliedPromotions,
            candidatePromos = candidates,
            conflicts = conflicts,
            lineDiscounts = lineDiscounts,
            appliedUnitPrices = appliedUnitPrices,
            totalDiscountFromPromos = totalDiscountFromPromos,
            freeItems = freeItems,
            voucherDiscount = voucherDiscount,
            selectedPromoStatus = selectedPromoStatus
        )
    }
}
