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
    val applicableIndices: List<Int>,
    /** Lignes cadeaux (0,00 DH) prévues par le palier atteint. */
    val giftItems: List<OrderItem> = emptyList(),
    val giftSummary: String? = null,
    /** Valeur totale de l'avantage client en DH TTC (remise + cadeaux + bon) : sert au choix de la meilleure offre. */
    val offerValue: Double = 0.0
)

data class PromotionConflict(
    val targetKey: String,
    val targetDisplay: String,
    /** Options triées de la plus avantageuse à la moins avantageuse. */
    val options: List<CandidatePromo>,
    /** Promotion effectivement retenue (choix du commercial ou meilleure offre automatique). */
    val chosenPromoId: String? = null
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

/**
 * Moteur promotionnel Bardahl Maroc — version mobile.
 *
 * PROMO-MOB-01 (rapport du 02/12/2026) : ce moteur applique exactement les mêmes règles que
 * react-web/src/utils/promotionEngine.js :
 *  - rattachement produit ↔ famille par code famille exact (BardahlFamilies.resolve = getFamilyInfo Web) ;
 *  - paliers : tranche [min ; max], sinon palier le plus élevé atteint ;
 *  - non-cumul : les promotions qui portent sur un même article (ou une même cible) sont mises en concurrence
 *    et seule la meilleure offre (valeur totale en DH TTC : remise + cadeaux + bon) est retenue ;
 *  - l'offre retenue est appliquée intégralement (remise % ET tous les cadeaux du palier).
 */
object PromotionEngine {

    fun getTargetFamilyList(promo: Promotion): List<String> {
        if (promo.targetFamilies.isNotEmpty()) return promo.targetFamilies.map { it.trim() }.filter { it.isNotEmpty() && !it.equals("null", true) }
        val raw = promo.targetFamily ?: return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.equals("null", true) }
    }

    /** Code famille canonique (FA00xx ou code dynamique) — identique à getFamilyInfo(...).code côté Web. */
    fun normalizeFamily(raw: String?): String = BardahlFamilies.resolve(raw).code.uppercase()

    /** Un code/libellé de catégorie produit appartient-il à l'une des familles ciblées ? (comparaison exacte) */
    fun categoryMatchesFamilies(categoryRaw: String?, targetFamilies: List<String>): Boolean {
        if (targetFamilies.isEmpty()) return false
        val itemInfo = BardahlFamilies.resolve(categoryRaw)
        val itemRawU = (categoryRaw ?: "").trim().uppercase()
        return targetFamilies.any { tf ->
            val tInfo = BardahlFamilies.resolve(tf)
            tInfo.code.equals(itemInfo.code, ignoreCase = true) ||
                (itemRawU.isNotEmpty() && tf.trim().uppercase() == itemRawU) ||
                tInfo.label.equals(itemInfo.label, ignoreCase = true)
        }
    }

    /** PROMO-ALL-02 : contrôle d'appartenance d'un produit à la famille liée à une promotion. */
    fun productBelongsToPromoFamily(product: Product?, promo: Promotion?): Boolean {
        if (product == null || promo == null || promo.targetType != PromoTargetType.FAMILY) return false
        return categoryMatchesFamilies(product.categoryId, getTargetFamilyList(promo))
    }

    /** Liste des produits sélectionnables pour une promotion Famille (aucune présélection). */
    fun productsForFamilyPromo(products: List<Product>, promo: Promotion?): List<Product> =
        products.filter { it.isActive && productBelongsToPromoFamily(it, promo) }
            .distinctBy { it.reference.trim().uppercase().ifEmpty { it.id } }
            .sortedBy { it.reference }

    private fun targetRefsOf(promo: Promotion): List<String> {
        val refs = if (promo.targetProductRefs.isNotEmpty()) promo.targetProductRefs
        else listOfNotNull(promo.targetProductRef, promo.targetProductId)
        return refs.map { it.trim() }.filter { it.isNotBlank() && !it.equals("null", true) }.distinct()
    }

    private fun isPromoActiveToday(promo: Promotion, today: String): Boolean {
        if (!promo.isActive) return false
        val start = promo.startDate.trim().take(10)
        val end = promo.endDate.trim().take(10)
        if (start.length == 10 && !start.equals("null", true) && start > today) return false
        if (end.length == 10 && !end.equals("null", true) && end < today) return false
        return true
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
        if (tier.min > 0.0 && !tier.min.isNaN()) tier.min else tier.threshold.toDouble()

    private fun tierMax(tier: PromotionTier): Double? =
        tier.max?.takeIf { !it.isNaN() && !it.isInfinite() }

    private fun isTierActive(tier: PromotionTier, type: PromotionType): Boolean =
        tier.discountPercent > 0.0 ||
            tier.freeQuantity > 0 ||
            tier.freeGifts.isNotEmpty() ||
            tier.voucherAmount > 0.0 ||
            (type == PromotionType.TYPE_5 && (tier.unitPrice ?: 0.0) > 0.0)

    /** Même règle que le Web : tranche exacte [min ; max], sinon palier le plus élevé si la valeur le dépasse. */
    private fun matchTier(tiers: List<PromotionTier>, currentVal: Double): PromotionTier? {
        if (tiers.isEmpty()) return null
        val sorted = tiers.sortedBy { tierMin(it) }
        val exact = sorted.firstOrNull { t ->
            val mx = tierMax(t)
            currentVal >= tierMin(t) && (mx == null || currentVal <= mx)
        }
        if (exact != null) return exact
        val highest = sorted.last()
        return if (currentVal >= tierMin(highest)) highest else null
    }

    fun evaluatePromotions(
        items: List<OrderItem>,
        allProducts: List<Product>,
        promotions: List<Promotion> = defaultPromotions,
        selectedChoices: Map<String, String> = emptyMap(),
        selectedPromoId: String? = "AUTO",
        today: String = java.time.LocalDate.now().toString()
    ): PromotionResult {
        if (items.isEmpty() || promotions.isEmpty() || selectedPromoId == "NONE") return PromotionResult()

        // Index produits par id / référence / code
        val productMap = mutableMapOf<String, Product>()
        allProducts.forEach { p ->
            if (p.id.isNotBlank()) productMap[p.id] = p
            if (p.reference.isNotBlank()) productMap[p.reference] = p
            if (p.code.isNotBlank()) productMap[p.code] = p
        }

        fun metaOf(itm: OrderItem): Product? = productMap[itm.productId] ?: productMap[itm.productReference]
        fun upbOf(itm: OrderItem): Int {
            val m = metaOf(itm)?.unitsPerBox ?: 0
            return when {
                m > 0 -> m
                itm.unitsPerBox > 0 -> itm.unitsPerBox
                else -> 1
            }
        }
        fun cartonsOf(itm: OrderItem): Int = itm.quantity / upbOf(itm)
        fun categoryOf(itm: OrderItem): String? = metaOf(itm)?.categoryId

        fun familyIndices(promo: Promotion): List<Int> {
            val famList = getTargetFamilyList(promo)
            return items.indices.filter { categoryMatchesFamilies(categoryOf(items[it]), famList) }
        }
        fun productIndices(promo: Promotion): List<Int> {
            val refs = targetRefsOf(promo).map { it.lowercase() }
            if (refs.isEmpty()) return emptyList()
            return items.indices.filter { idx ->
                val itm = items[idx]
                val meta = metaOf(itm)
                val keys = listOfNotNull(itm.productId, itm.productReference, meta?.id, meta?.reference, meta?.code)
                    .map { it.trim().lowercase() }.filter { it.isNotBlank() }
                refs.any { it in keys }
            }
        }
        fun conditionValue(promo: Promotion, idxs: List<Int>): Double =
            if (promo.type == PromotionType.TYPE_4) idxs.sumOf { items[it].unitPriceTtc * items[it].quantity }
            else idxs.sumOf { cartonsOf(items[it]) }.toDouble()

        // Statut de l'offre choisie manuellement
        var selectedPromoStatus: SelectedPromoStatus? = null
        if (!selectedPromoId.isNullOrBlank() && selectedPromoId != "AUTO") {
            val chosen = promotions.find { it.id == selectedPromoId }
            if (chosen != null) {
                val idxs = if (chosen.targetType == PromoTargetType.FAMILY) familyIndices(chosen) else productIndices(chosen)
                val currentVal = conditionValue(chosen, idxs)
                val minThreshold = if (chosen.tiers.isNotEmpty()) {
                    val validTiers = chosen.tiers.filter { isTierActive(it, chosen.type) }
                    if (validTiers.isNotEmpty()) validTiers.minOf { tierMin(it) } else chosen.tiers.minOf { tierMin(it) }
                } else chosen.threshold
                val famList = getTargetFamilyList(chosen)
                val targetLabel = if (chosen.targetType == PromoTargetType.FAMILY) {
                    if (famList.size > 1) "les familles ${famList.joinToString(", ")}" else "la famille ${famList.firstOrNull() ?: chosen.targetFamily ?: ""}"
                } else {
                    val refs = targetRefsOf(chosen)
                    if (refs.size > 1) "${refs.size} réf. Bardahl" else (chosen.targetProductName?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: refs.firstOrNull() ?: "ce produit")
                }
                selectedPromoStatus = SelectedPromoStatus(
                    promo = chosen,
                    isReached = currentVal >= minThreshold,
                    currentValue = currentVal,
                    threshold = minThreshold,
                    missingValue = maxOf(0.0, minThreshold - currentVal),
                    unitLabel = if (chosen.type == PromotionType.TYPE_4) "DH TTC" else "carton(s)",
                    targetLabel = targetLabel
                )
            }
        }

        // Promotions candidates
        val activePromos = promotions.filter { isPromoActiveToday(it, today) }
        val promosToEvaluate = if (!selectedPromoId.isNullOrBlank() && selectedPromoId != "AUTO") {
            activePromos.filter { it.id == selectedPromoId }
        } else activePromos

        val candidates = mutableListOf<CandidatePromo>()
        promosToEvaluate.forEach { promo ->
            val isFamily = promo.targetType == PromoTargetType.FAMILY
            val idxs = if (isFamily) familyIndices(promo) else productIndices(promo)
            if (idxs.isEmpty()) return@forEach
            val currentVal = conditionValue(promo, idxs)

            var appliedTier: PromotionTier? = null
            val eligible = if (promo.tiers.isNotEmpty()) {
                appliedTier = matchTier(promo.tiers, currentVal)
                appliedTier != null && isTierActive(appliedTier, promo.type)
            } else {
                currentVal >= promo.threshold && (promo.type != PromotionType.TYPE_5 || (promo.unitPrice ?: 0.0) > 0.0)
            }
            if (!eligible) return@forEach

            var effDiscount = appliedTier?.discountPercent ?: promo.discountPercent
            var effFreeQty = appliedTier?.let { t -> if (t.freeGifts.isNotEmpty()) t.freeGifts.take(3).sumOf { maxOf(1, it.qty) } else t.freeQuantity } ?: promo.freeQuantity
            var effVoucher = appliedTier?.voucherAmount ?: promo.voucherAmount
            var effUnitPrice: Double? = appliedTier?.unitPrice ?: promo.unitPrice
            // Application stricte des types (identique Web)
            when (promo.type) {
                PromotionType.TYPE_1 -> { effFreeQty = 0; effVoucher = 0.0; effUnitPrice = null }
                PromotionType.TYPE_2 -> { effVoucher = 0.0; effUnitPrice = null }
                PromotionType.TYPE_3 -> { effFreeQty = 0; effDiscount = 0.0; effUnitPrice = null }
                PromotionType.TYPE_4 -> { effFreeQty = 0; effVoucher = 0.0; effUnitPrice = null }
                PromotionType.TYPE_5 -> { effFreeQty = 0; effVoucher = 0.0; effDiscount = 0.0 }
            }

            // Cadeaux du palier atteint
            val gifts = mutableListOf<OrderItem>()
            var giftSummary: String? = null
            if (promo.type == PromotionType.TYPE_2 && effFreeQty > 0) {
                if (promo.freeItemType == FreeItemType.SAME_PRODUCT) {
                    val src = items[idxs.first()]
                    val upb = upbOf(src)
                    val freeUnits = effFreeQty * upb
                    gifts.add(OrderItem(productId = src.productId, productName = src.productName, productReference = src.productReference,
                        quantity = 0, freeQuantity = freeUnits, unitPriceTtc = 0.0, unitsPerBox = upb, promoTag = "Cadeau: ${promo.name}"))
                    giftSummary = "$effFreeQty carton(s) gratuit(s) de ${src.productName} ($freeUnits un.)"
                } else {
                    val tierGifts = appliedTier?.freeGifts?.take(3).orEmpty()
                    val giftSpecs: List<Pair<String, Int>> = if (tierGifts.isNotEmpty()) {
                        tierGifts.map { it.ref to maxOf(1, it.qty) }
                    } else {
                        val refs = if (promo.freeProductRefs.isNotEmpty()) promo.freeProductRefs.take(3)
                        else listOfNotNull(promo.freeProductRef ?: promo.freeProductId).filter { !it.equals("null", true) }.take(3)
                        refs.map { r -> r to (promo.freeProductQuantities[r] ?: (if (effFreeQty > 0) effFreeQty else 1)) }
                    }
                    val names = mutableListOf<String>()
                    giftSpecs.forEach { (gRef, gQty) ->
                        val giftMeta = productMap[gRef] ?: allProducts.find { it.reference.equals(gRef, true) || it.id == gRef || it.code.equals(gRef, true) }
                        val giftRef = giftMeta?.reference ?: gRef
                        val giftName = giftMeta?.name ?: tierGifts.firstOrNull { it.ref == gRef }?.name?.takeIf { it.isNotBlank() } ?: promo.freeProductName?.takeIf { !it.equals("null", true) } ?: giftRef
                        val upb = giftMeta?.unitsPerBox?.takeIf { it > 0 } ?: 12
                        val freeUnits = gQty * upb
                        names.add("$gQty ctn de $giftName")
                        gifts.add(OrderItem(productId = giftMeta?.id ?: gRef, productName = giftName, productReference = giftRef,
                            quantity = 0, freeQuantity = freeUnits, unitPriceTtc = 0.0, unitsPerBox = upb, promoTag = "Cadeau: ${promo.name}"))
                    }
                    if (names.isNotEmpty()) {
                        giftSummary = if (tierGifts.isNotEmpty()) "Cadeaux palier (${appliedTier?.let { tierMin(it).toInt() } ?: 0}+) : ${names.joinToString(" + ")}"
                        else "Cadeaux offerts : ${names.joinToString(" + ")}"
                    }
                }
            }

            // Valeur client de l'offre (DH TTC) pour l'arbitrage "meilleure offre"
            var value = 0.0
            if (effDiscount > 0.0) value += idxs.sumOf { items[it].unitPriceTtc * items[it].quantity * effDiscount / 100.0 }
            if (promo.type == PromotionType.TYPE_5 && (effUnitPrice ?: 0.0) > 0.0) {
                value += idxs.sumOf { i -> maxOf(0.0, items[i].unitPriceTtc - effUnitPrice!!) * items[i].quantity }
            }
            gifts.forEach { g ->
                val gm = productMap[g.productId] ?: productMap[g.productReference]
                val price = gm?.unitPriceTtc ?: items.firstOrNull { it.productId == g.productId || it.productReference == g.productReference }?.unitPriceTtc ?: 0.0
                value += price * g.freeQuantity
            }
            if (promo.type == PromotionType.TYPE_3) value += effVoucher

            val famList = if (isFamily) getTargetFamilyList(promo) else emptyList()
            val refs = targetRefsOf(promo)
            val targetKey = if (isFamily) "FAM_${famList.map { it.uppercase() }.sorted().joinToString("_")}" else "PRODS_${refs.sorted().joinToString("_")}"
            val targetDisplay = if (isFamily) {
                if (famList.size > 1) "Familles « ${famList.joinToString(", ")} »" else "Famille « ${famList.firstOrNull() ?: promo.targetFamily ?: ""} »"
            } else {
                if (refs.size > 1) "${refs.size} réf. Bardahl (${refs.take(3).joinToString(", ")}${if (refs.size > 3) "..." else ""})"
                else (promo.targetProductName?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: refs.firstOrNull() ?: "Produit")
            }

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
                    applicableIndices = idxs,
                    giftItems = gifts,
                    giftSummary = giftSummary,
                    offerValue = value
                )
            )
        }

        // Non-cumul : regroupement des promotions concurrentes (même cible OU au moins un article commun)
        val bestFirst = compareByDescending<CandidatePromo> { Math.round(it.offerValue * 100.0) }
            .thenByDescending { it.freeQuantity }
            .thenByDescending { it.discountPercent }
            .thenBy { candidates.indexOf(it) }

        val conflicts = mutableListOf<PromotionConflict>()
        val retained = mutableListOf<CandidatePromo>()
        val visited = BooleanArray(candidates.size)
        for (i in candidates.indices) {
            if (visited[i]) continue
            val group = mutableListOf<CandidatePromo>()
            val queue = ArrayDeque<Int>()
            queue.add(i); visited[i] = true
            while (queue.isNotEmpty()) {
                val cur = candidates[queue.removeFirst()]
                group.add(cur)
                for (j in candidates.indices) {
                    if (visited[j]) continue
                    val other = candidates[j]
                    if (cur.targetKey == other.targetKey || cur.applicableIndices.any { it in other.applicableIndices }) {
                        visited[j] = true; queue.add(j)
                    }
                }
            }
            if (group.size == 1) {
                retained.add(group.first())
            } else {
                val sorted = group.sortedWith(bestFirst)
                val conflictKey = group.map { it.targetKey }.distinct().sorted().joinToString("|")
                val conflictDisplay = group.map { it.targetDisplay }.distinct().joinToString(" / ")
                val manualId = selectedChoices[conflictKey] ?: group.firstNotNullOfOrNull { selectedChoices[it.targetKey] }
                val chosen = sorted.firstOrNull { it.promo.id == manualId } ?: sorted.first()
                conflicts.add(PromotionConflict(conflictKey, conflictDisplay, sorted, chosen.promo.id))
                retained.add(chosen)
            }
        }

        // Application intégrale de l'offre retenue
        val lineDiscounts = mutableMapOf<Int, Double>()
        val appliedUnitPrices = mutableMapOf<Int, Double>()
        val freeItems = mutableListOf<OrderItem>()
        var voucherDiscount = 0.0
        val appliedPromotions = mutableListOf<AppliedPromotionInfo>()

        retained.forEach { cp ->
            if (cp.discountPercent > 0.0) {
                cp.applicableIndices.forEach { idx -> lineDiscounts[idx] = maxOf(lineDiscounts[idx] ?: 0.0, cp.discountPercent) }
            }
            freeItems.addAll(cp.giftItems)
            var summary = cp.giftSummary
            if (cp.promo.type == PromotionType.TYPE_3 && cp.voucherAmount > 0.0) voucherDiscount += cp.voucherAmount
            if (cp.promo.type == PromotionType.TYPE_5 && (cp.unitPrice ?: 0.0) > 0.0) {
                val newPrice = cp.unitPrice!!
                cp.applicableIndices.forEach { idx ->
                    appliedUnitPrices[idx] = newPrice
                }
                summary = "Prix dégressif appliqué : %.2f DH TTC / un.".format(java.util.Locale.US, newPrice)
            }
            val conditionReachedText = if (cp.promo.type == PromotionType.TYPE_4) {
                "%.2f DH (Seuil : %.2f DH)".format(java.util.Locale.US, cp.currentConditionValue, cp.threshold)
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
                    giftSummary = summary,
                    freeQuantity = cp.freeQuantity,
                    voucherAmount = cp.voucherAmount,
                    unitPrice = cp.unitPrice
                )
            )
        }

        // Montant total des remises promo (sans double comptage, sur le prix effectif)
        var totalDiscountFromPromos = 0.0
        lineDiscounts.forEach { (idx, pct) ->
            val item = items.getOrNull(idx) ?: return@forEach
            val effectivePrice = appliedUnitPrices[idx] ?: item.unitPriceTtc
            totalDiscountFromPromos += (effectivePrice * item.quantity) * (pct / 100.0)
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
