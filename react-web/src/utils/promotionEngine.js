import { getFamilyInfo } from '../data/familiesData.js'

/**
 * Moteur Promotionnel Bardahl Maroc (Version Évoluée Paliers Dynamiques & Multi-Références)
 * 
 * Conforme aux spécifications du Rapport de Modifications Fonctionnelles :
 * - Évolution n°1 : Classification par familles administrables
 * - Évolution n°2 : Sélection de plusieurs références produit (Multi-références)
 * - Évolution n°3 : Paliers dynamiques de quantité de cartons avec remise (Tranches progressives)
 * - Évolution n°4 : Paliers quantité + carton gratuit (Option A Même Réf ou Option B Réf Distincte)
 * - Évolution n°5 : Paliers sur montant total en DH TTC
 * - Règle de non-cumul avec arbitrage automatique et choix du commercial
 * - Préservation des remises individuelles par produit et gratuités à 0,00 DH TTC
 */

/**
 * @typedef {Object} PromotionTier
 * @property {string} [id]
 * @property {number} min - Quantité ou montant de départ
 * @property {number|null} [max] - Quantité ou montant de fin (null = "et plus" / ∞)
 * @property {number} [threshold] - Rétrocompatibilité seuil unique
 * @property {number} discountPercent - Taux de remise (%)
 * @property {number} [freeQuantity] - Cartons gratuits
 * @property {number} [voucherAmount] - Bon d'achat immédiat (DH TTC)
 */

/**
 * @typedef {Object} Promotion
 * @property {string} id
 * @property {string} name
 * @property {string} description
 * @property {string} type - 'TYPE_1' | 'TYPE_2' | 'TYPE_3' | 'TYPE_4'
 * @property {string} targetType - 'FAMILY' | 'PRODUCT'
 * @property {string} [targetFamily] - Nom de la famille/catégorie
 * @property {Array<string>} [targetProductRefs] - Multi-références ciblées
 * @property {string} [targetProductRef] - Rétrocompatibilité mono-référence
 * @property {string} [targetProductId]
 * @property {string} [targetProductName]
 * @property {number} [threshold] - Seuil de repli
 * @property {number} [discountPercent] - Taux de remise de repli
 * @property {string} [freeItemType] - 'SAME_PRODUCT' | 'DIFFERENT_PRODUCT'
 * @property {number} [freeQuantity] - Cartons gratuits de repli
 * @property {string} [freeProductId]
 * @property {string} [freeProductRef]
 * @property {string} [freeProductName]
 * @property {Array<PromotionTier>} [tiers] - Tranches dynamiques
 * @property {number} [voucherAmount] - Bon d'achat de repli
 * @property {boolean} isActive
 * @property {string} [startDate]
 * @property {string} [endDate]
 */

/**
 * Évalue les promotions applicables sur un ensemble d'articles commandés.
 * 
 * @param {Array} selectedProducts - Articles dans le panier de commande
 * @param {Array} allProducts - Catalogue complet des produits
 * @param {Array<Promotion>} promotions - Liste des promotions configurées
 * @param {Object} selectedChoices - Choix manuels faits par le commercial pour les conflits { [conflictKey]: promoId }
 * @param {string} selectedPromoId - 'AUTO' | 'NONE' | promoId
 * @returns {Object} Résultat complet de l'analyse promotionnelle
 */
export function evaluatePromotions(selectedProducts = [], allProducts = [], promotions = [], selectedChoices = {}, selectedPromoId = 'AUTO') {
  if (!selectedProducts || selectedProducts.length === 0 || !promotions || promotions.length === 0 || selectedPromoId === 'NONE') {
    return {
      appliedPromotions: [],
      candidatePromos: [],
      conflicts: [],
      lineDiscounts: {},
      totalDiscountFromPromos: 0,
      freeItems: [],
      voucherDiscount: 0,
      eligiblePromosCount: 0,
      selectedPromoStatus: selectedPromoId === 'NONE' ? { isNone: true } : null
    }
  }

  // 1. Indexer les produits avec leur catégorie/famille et métadonnées
  const productMetaMap = {}
  allProducts.forEach(p => {
    productMetaMap[p.id] = p
    if (p.reference) productMetaMap[p.reference] = p
    if (p.code) productMetaMap[p.code] = p
  })

  // 2. Calculer les statistiques par Famille et par Produit dans la commande
  const familyStats = {}
  const productStats = {}

  selectedProducts.forEach((item, idx) => {
    const qty = parseInt(item.qty || 1, 10)
    const priceTtc = parseFloat(item.priceTtc || 0)
    const lineTotal = priceTtc * qty

    const meta = productMetaMap[item.productId] || productMetaMap[item.reference] || {}
    const unitsPerBox = parseInt(item.unitsPerBox || meta.unitsPerBox || meta.unitsPerCarton || 1, 10) || 1
    // Règle fonctionnelle § 4 & 18.1 : Conversion des unités saisies en cartons éligibles complets
    const eligibleCartons = Math.floor(qty / unitsPerBox)
    const rawCategory = String(meta.category || item.category || 'AUTRES').trim()
    const famInfo = getFamilyInfo(rawCategory)
    const canonicalCode = (famInfo.code || 'AUTRES').toUpperCase()
    const famLabelUpper = (famInfo.label || 'AUTRES').toUpperCase()
    const rawUpper = rawCategory.toUpperCase()

    // Par famille (indexé sous tous les alias canoniques pour garantir la liaison fiche produit 100% effective)
    const familyKeys = Array.from(new Set([
      canonicalCode,
      famLabelUpper,
      rawUpper,
      (famInfo.id || '').toUpperCase(),
      (meta.category_id || '').toUpperCase(),
      (item.category_id || '').toUpperCase()
    ])).filter(Boolean)
    familyKeys.forEach(fKey => {
      if (!familyStats[fKey]) {
        familyStats[fKey] = { totalCartons: 0, totalUnits: 0, totalAmountTtc: 0, items: [] }
      }
      familyStats[fKey].totalCartons += eligibleCartons
      familyStats[fKey].totalUnits += qty
      familyStats[fKey].totalAmountTtc += lineTotal
      familyStats[fKey].items.push({ item, idx, eligibleCartons, unitsPerBox })
    })

    // Par produit individuel (par référence et ID)
    const prodKey = String(item.reference || item.productId || 'UNKNOWN').trim()
    if (!productStats[prodKey]) {
      productStats[prodKey] = { totalCartons: 0, totalUnits: 0, totalAmountTtc: 0, items: [] }
    }
    productStats[prodKey].totalCartons += eligibleCartons
    productStats[prodKey].totalUnits += qty
    productStats[prodKey].totalAmountTtc += lineTotal
    productStats[prodKey].items.push({ item, idx, eligibleCartons, unitsPerBox })
  })

  // 3. Calcul du statut de l'offre spécifique si une offre précise est sélectionnée
  let selectedPromoStatus = null
  if (selectedPromoId && selectedPromoId !== 'AUTO') {
    const chosenPromo = promotions.find(p => p.id === selectedPromoId)
    if (chosenPromo) {
      let currentVal = 0
      if (chosenPromo.targetType === 'FAMILY') {
        const famList = (chosenPromo.targetFamilies && Array.isArray(chosenPromo.targetFamilies) && chosenPromo.targetFamilies.length > 0)
          ? chosenPromo.targetFamilies
          : (chosenPromo.targetFamily ? chosenPromo.targetFamily.split(',').map(s => s.trim()).filter(Boolean) : [])

        let sumCartons = 0
        let sumAmount = 0
        famList.forEach(rawFam => {
          const targetFamInfo = getFamilyInfo(rawFam)
          const st = familyStats[targetFamInfo.code.toUpperCase()] ||
                     familyStats[targetFamInfo.label.toUpperCase()] ||
                     familyStats[(targetFamInfo.id || '').toUpperCase()] ||
                     familyStats[rawFam.toUpperCase()]
          if (st) {
            sumCartons += st.totalCartons
            sumAmount += st.totalAmountTtc
          }
        })
        currentVal = chosenPromo.type === 'TYPE_4' ? sumAmount : sumCartons
      } else {
        // Multi-références ou mono-référence
        const targetRefs = (chosenPromo.targetProductRefs && Array.isArray(chosenPromo.targetProductRefs) && chosenPromo.targetProductRefs.length > 0)
          ? chosenPromo.targetProductRefs
          : (chosenPromo.targetProductRef ? [chosenPromo.targetProductRef] : (chosenPromo.targetProductId ? [chosenPromo.targetProductId] : []))
        
        let sumCartons = 0
        let sumAmount = 0
        selectedProducts.forEach(item => {
          const itemRef = String(item.reference || '').trim()
          const itemId = String(item.productId || '').trim()
          if (targetRefs.some(r => r === itemRef || r === itemId)) {
            const qty = parseInt(item.qty || 1, 10)
            const meta = productMetaMap[item.productId] || productMetaMap[item.reference] || {}
            const unitsPerBox = parseInt(item.unitsPerBox || meta.unitsPerBox || meta.unitsPerCarton || 1, 10) || 1
            const cartons = Math.floor(qty / unitsPerBox)
            const price = parseFloat(item.priceTtc || 0)
            sumCartons += cartons
            sumAmount += (price * qty)
          }
        })
        currentVal = chosenPromo.type === 'TYPE_4' ? sumAmount : sumCartons
      }

      // Seuil minimal pour débloquer le 1er palier avec avantage
      let minThreshold = chosenPromo.threshold || 10
      if (chosenPromo.tiers && Array.isArray(chosenPromo.tiers) && chosenPromo.tiers.length > 0) {
        // Trouver le premier palier qui apporte un avantage (> 0% remise ou > 0 gratuit ou > 0 bon ou prix dégressif > 0)
        const avantageTiers = chosenPromo.tiers.filter(t => (
          t.discountPercent > 0 || 
          (t.freeQuantity || 0) > 0 || 
          (t.voucherAmount || 0) > 0 || 
          (chosenPromo.type === 'TYPE_5' && (t.unitPrice || 0) > 0)
        ))
        if (avantageTiers.length > 0) {
          minThreshold = Math.min(...avantageTiers.map(t => t.min !== undefined && t.min !== null ? parseFloat(t.min) : (t.threshold || 0)))
        } else {
          minThreshold = Math.min(...chosenPromo.tiers.map(t => t.min !== undefined && t.min !== null ? parseFloat(t.min) : (t.threshold || 0)))
        }
      }

      const isReached = currentVal >= minThreshold
      const missingValue = Math.max(0, minThreshold - currentVal)
      const unitLabel = chosenPromo.type === 'TYPE_4' ? 'DH TTC' : 'carton(s)'
      const chosenFamList = (chosenPromo.targetFamilies && Array.isArray(chosenPromo.targetFamilies) && chosenPromo.targetFamilies.length > 0)
        ? chosenPromo.targetFamilies
        : (chosenPromo.targetFamily ? chosenPromo.targetFamily.split(',').map(s => s.trim()).filter(Boolean) : [])
      const targetLabel = chosenPromo.targetType === 'FAMILY' 
        ? (chosenFamList.length > 1 ? `les familles ${chosenFamList.join(', ')}` : `la famille ${chosenFamList[0] || chosenPromo.targetFamily}`)
        : (chosenPromo.targetProductRefs && chosenPromo.targetProductRefs.length > 1
            ? `${chosenPromo.targetProductRefs.length} réf. Bardahl`
            : (chosenPromo.targetProductName || chosenPromo.targetProductRef || 'ce produit'))

      selectedPromoStatus = {
        promo: chosenPromo,
        isReached,
        currentVal,
        threshold: minThreshold,
        missingValue,
        unitLabel,
        targetLabel
      }
    }
  }

  // 4. Identifier les promotions éligibles
  const candidatePromos = []
  const todayStr = new Date().toISOString().substring(0, 10)
  const activePromos = promotions.filter(p => {
    if (p.isActive === false) return false
    if (p.startDate && p.startDate > todayStr) return false
    if (p.endDate && p.endDate < todayStr) return false
    return true
  })
  const promosToEvaluate = (selectedPromoId && selectedPromoId !== 'AUTO')
    ? activePromos.filter(p => p.id === selectedPromoId)
    : activePromos

  promosToEvaluate.forEach(promo => {
    let isEligible = false
    let currentConditionValue = 0
    let applicableItems = []
    let appliedTier = null
    let targetKey = ''
    let targetDisplay = ''

    if (promo.targetType === 'FAMILY') {
      const famList = (promo.targetFamilies && Array.isArray(promo.targetFamilies) && promo.targetFamilies.length > 0)
        ? promo.targetFamilies
        : (promo.targetFamily ? promo.targetFamily.split(',').map(s => s.trim()).filter(Boolean) : [])
      
      targetKey = `FAM_${famList.slice().sort().join('_')}`
      targetDisplay = famList.length > 1
        ? `Familles « ${famList.join(', ')} »`
        : `Famille « ${famList[0] || promo.targetFamily} »`

      let aggCartons = 0
      let aggAmount = 0
      const aggItems = []
      famList.forEach(rawFam => {
        const targetFamInfo = getFamilyInfo(rawFam)
        const stats = familyStats[targetFamInfo.code.toUpperCase()] ||
                      familyStats[targetFamInfo.label.toUpperCase()] ||
                      familyStats[(targetFamInfo.id || '').toUpperCase()] ||
                      familyStats[rawFam.toUpperCase()]
        if (stats && stats.items.length > 0) {
          aggCartons += stats.totalCartons
          aggAmount += stats.totalAmountTtc
          aggItems.push(...stats.items)
        }
      })

      if (aggItems.length > 0) {
        currentConditionValue = promo.type === 'TYPE_4' ? aggAmount : aggCartons
        applicableItems = aggItems
      }
    } else {
      // Cible = Produit spécifique (Mono ou Multi-références)
      const targetRefs = (promo.targetProductRefs && Array.isArray(promo.targetProductRefs) && promo.targetProductRefs.length > 0)
        ? promo.targetProductRefs.map(r => String(r).trim())
        : (promo.targetProductRef ? [String(promo.targetProductRef).trim()] : (promo.targetProductId ? [String(promo.targetProductId).trim()] : []))

      targetKey = `PRODS_${targetRefs.slice().sort().join('_')}`
      targetDisplay = targetRefs.length > 1
        ? `${targetRefs.length} réf. Bardahl (${targetRefs.slice(0, 3).join(', ')}${targetRefs.length > 3 ? '...' : ''})`
        : (promo.targetProductName || targetRefs[0] || 'Produit')

      // Cumuler tous les articles du panier correspondant à ces références
      let matchedCartons = 0
      let matchedAmount = 0
      const matchedItems = []

      selectedProducts.forEach((item, idx) => {
        const itemRef = String(item.reference || item.productReference || '').trim()
        const itemId = String(item.productId || item.id || '').trim()
        const isMatch = targetRefs.some(ref => ref === itemRef || ref === itemId)
        if (isMatch) {
          const qty = parseInt(item.qty || 1, 10)
          const meta = productMetaMap[item.productId] || productMetaMap[item.reference] || {}
          const unitsPerBox = parseInt(item.unitsPerBox || meta.unitsPerBox || meta.unitsPerCarton || 1, 10) || 1
          const cartons = Math.floor(qty / unitsPerBox)
          const price = parseFloat(item.priceTtc || 0)
          matchedCartons += cartons
          matchedAmount += (price * qty)
          matchedItems.push({ item, idx, eligibleCartons: cartons, unitsPerBox })
        }
      })

      if (matchedItems.length > 0) {
        currentConditionValue = promo.type === 'TYPE_4' ? matchedAmount : matchedCartons
        applicableItems = matchedItems
      }
    }

    // Évaluation des seuils / tranches dynamiques
    if (applicableItems.length > 0) {
      if (promo.tiers && Array.isArray(promo.tiers) && promo.tiers.length > 0) {
        // Normaliser et trier les paliers par min croissant
        const normalizedTiers = promo.tiers.map(t => {
          const minVal = t.min !== undefined && t.min !== null && t.min !== ''
            ? parseFloat(t.min)
            : (t.threshold !== undefined ? parseFloat(t.threshold) : 0)
          const maxVal = (t.max !== undefined && t.max !== null && t.max !== '' && !isNaN(t.max))
            ? parseFloat(t.max)
            : null
          const unitPriceVal = (t.unitPrice !== undefined && t.unitPrice !== null && t.unitPrice !== '' && !isNaN(t.unitPrice))
            ? parseFloat(t.unitPrice)
            : null
          const tierGifts = Array.isArray(t.freeGifts) ? t.freeGifts.slice(0, 3) : []
          const tierFreeQty = tierGifts.length > 0
            ? tierGifts.reduce((s, g) => s + (parseInt(g.qty, 10) || 1), 0)
            : parseInt(t.freeQuantity || 0, 10)
          return {
            ...t,
            minVal,
            maxVal,
            discountPercent: parseFloat(t.discountPercent || 0),
            freeQuantity: tierFreeQty,
            freeGifts: tierGifts,
            voucherAmount: parseFloat(t.voucherAmount || 0),
            unitPrice: unitPriceVal
          }
        }).sort((a, b) => a.minVal - b.minVal)

        // 1. Chercher la tranche exacte : currentConditionValue >= min && (max == null || currentConditionValue <= max)
        const matched = normalizedTiers.find(t => {
          if (currentConditionValue < t.minVal) return false
          if (t.maxVal !== null && currentConditionValue > t.maxVal) return false
          return true
        })

        // 2. Si la quantité/montant dépasse la dernière tranche configurée fermée, prendre le palier le plus élevé
        const highestTier = normalizedTiers[normalizedTiers.length - 1]
        const fallbackTier = (currentConditionValue >= highestTier.minVal) ? highestTier : null

        appliedTier = matched || fallbackTier

        // La promotion est applicable si elle accorde un avantage concret (remise > 0% ou gratuité > 0 ou bon > 0 ou prix vente > 0)
        if (appliedTier && (
          appliedTier.discountPercent > 0 || 
          appliedTier.freeQuantity > 0 || 
          appliedTier.voucherAmount > 0 ||
          (promo.type === 'TYPE_5' && appliedTier.unitPrice !== null && appliedTier.unitPrice > 0)
        )) {
          isEligible = true
        }
      } else {
        // Seuil unique classique de repli
        const th = parseFloat(promo.threshold || 0)
        if (currentConditionValue >= th) {
          if (promo.type === 'TYPE_5') {
            if (promo.unitPrice !== undefined && promo.unitPrice !== null && parseFloat(promo.unitPrice) > 0) {
              isEligible = true
            }
          } else {
            isEligible = true
          }
        }
      }
    }

    if (isEligible) {
      let effectiveDiscount = appliedTier && appliedTier.discountPercent !== undefined 
        ? appliedTier.discountPercent 
        : parseFloat(promo.discountPercent || 0)
      let effectiveFreeQty = appliedTier && appliedTier.freeQuantity !== undefined 
        ? appliedTier.freeQuantity 
        : parseInt(promo.freeQuantity || 0, 10)
      let effectiveVoucher = appliedTier && appliedTier.voucherAmount !== undefined 
        ? appliedTier.voucherAmount 
        : parseFloat(promo.voucherAmount || 0)
      let effectiveUnitPrice = appliedTier && appliedTier.unitPrice !== null && appliedTier.unitPrice !== undefined
        ? appliedTier.unitPrice
        : (promo.unitPrice !== undefined && promo.unitPrice !== null ? parseFloat(promo.unitPrice) : null)

      // Strict enforcement of Types (§ 12, § 13, § 14, § 18.8)
      if (promo.type === 'TYPE_1') {
        effectiveFreeQty = 0
        effectiveVoucher = 0
        effectiveUnitPrice = null
      } else if (promo.type === 'TYPE_3') {
        effectiveFreeQty = 0
        effectiveDiscount = 0
        effectiveUnitPrice = null
      } else if (promo.type === 'TYPE_4') {
        effectiveFreeQty = 0
        effectiveVoucher = 0
        effectiveUnitPrice = null
      } else if (promo.type === 'TYPE_2') {
        effectiveVoucher = 0
        effectiveUnitPrice = null
      } else if (promo.type === 'TYPE_5') {
        effectiveFreeQty = 0
        effectiveVoucher = 0
        effectiveDiscount = 0
      }

      // Cadeaux prévus par le palier atteint (calculés ici pour évaluer la valeur réelle de l'offre)
      const { giftItems, giftSummary } = buildGiftItems(promo, appliedTier, effectiveFreeQty, applicableItems, productMetaMap, allProducts)

      // PROMO-MOB-01 : valeur client de l'offre en DH TTC (remise + cadeaux + bon + prix dégressif)
      let offerValue = 0
      applicableItems.forEach(({ item }) => {
        const lineGross = parseFloat(item.priceTtc || 0) * parseInt(item.qty || 0, 10)
        if (effectiveDiscount > 0) offerValue += lineGross * (effectiveDiscount / 100)
        if (promo.type === 'TYPE_5' && effectiveUnitPrice > 0) {
          offerValue += Math.max(0, parseFloat(item.priceTtc || 0) - effectiveUnitPrice) * parseInt(item.qty || 0, 10)
        }
      })
      giftItems.forEach(g => { offerValue += (g.unitValueTtc || 0) * (g.giftUnits || 0) })
      if (promo.type === 'TYPE_3') offerValue += effectiveVoucher

      candidatePromos.push({
        promo,
        targetKey,
        targetDisplay,
        currentConditionValue,
        threshold: appliedTier ? appliedTier.minVal : promo.threshold,
        appliedTier,
        discountPercent: effectiveDiscount,
        freeQuantity: effectiveFreeQty,
        voucherAmount: effectiveVoucher,
        unitPrice: effectiveUnitPrice,
        applicableItems,
        giftItems,
        giftSummary,
        offerValue
      })
    }
  })

  // 5. Non-cumul (PROMO-MOB-01) : les promotions qui portent sur une même cible OU sur au moins un même
  //    article sont concurrentes ; seule la meilleure offre (valeur client en DH TTC) est retenue,
  //    sauf choix explicite du commercial.
  const bestFirst = (a, b) => {
    const dv = Math.round(b.offerValue * 100) - Math.round(a.offerValue * 100)
    if (dv !== 0) return dv
    if (b.freeQuantity !== a.freeQuantity) return b.freeQuantity - a.freeQuantity
    if (b.discountPercent !== a.discountPercent) return b.discountPercent - a.discountPercent
    return candidatePromos.indexOf(a) - candidatePromos.indexOf(b)
  }

  const conflicts = []
  const retainedPromos = []
  const visited = new Array(candidatePromos.length).fill(false)
  for (let i = 0; i < candidatePromos.length; i++) {
    if (visited[i]) continue
    const group = []
    const queue = [i]
    visited[i] = true
    while (queue.length > 0) {
      const cur = candidatePromos[queue.shift()]
      group.push(cur)
      const curIdx = new Set(cur.applicableItems.map(a => a.idx))
      for (let j = 0; j < candidatePromos.length; j++) {
        if (visited[j]) continue
        const other = candidatePromos[j]
        if (other.targetKey === cur.targetKey || other.applicableItems.some(a => curIdx.has(a.idx))) {
          visited[j] = true
          queue.push(j)
        }
      }
    }

    if (group.length === 1) {
      retainedPromos.push(group[0])
    } else {
      const sorted = [...group].sort(bestFirst)
      const conflictKey = Array.from(new Set(group.map(g => g.targetKey))).sort().join('|')
      const manualId = selectedChoices[conflictKey] || group.map(g => selectedChoices[g.targetKey]).find(Boolean)
      const chosen = sorted.find(cp => cp.promo.id === manualId) || sorted[0]
      conflicts.push({
        targetKey: conflictKey,
        targetDisplay: Array.from(new Set(group.map(g => g.targetDisplay))).join(' / '),
        options: sorted,
        chosenPromoId: chosen.promo.id
      })
      retainedPromos.push(chosen)
    }
  }

  // 6. Calcul des avantages concrets et application
  const lineDiscounts = {}
  const appliedUnitPrices = {}
  let totalDiscountFromPromos = 0
  const freeItems = []
  let voucherDiscount = 0
  const appliedPromotions = []

  retainedPromos.forEach(cp => {
    const { promo, discountPercent, freeQuantity, voucherAmount, unitPrice, applicableItems, currentConditionValue, threshold, targetDisplay, appliedTier } = cp

    // A. Remise en % sur les articles de la cible
    let promoItemsSubtotal = 0
    if (discountPercent > 0 && applicableItems.length > 0) {
      applicableItems.forEach(({ item, idx }) => {
        lineDiscounts[idx] = Math.max(lineDiscounts[idx] || 0, discountPercent)
        const itemTotal = (item.priceTtc || 0) * (item.qty || 1)
        promoItemsSubtotal += itemTotal
      })
    }

    // B. Cartons gratuits (Type 2) : tous les cadeaux du palier retenu
    let giftSummary = cp.giftSummary || null
    ;(cp.giftItems || []).forEach(g => {
      const { unitValueTtc, giftUnits, ...freeItem } = g
      freeItems.push(freeItem)
    })

    // C. Bon d'achat fixe immédiat (Type 3 uniquement, déduit globalement sur le bon de commande)
    if (promo.type === 'TYPE_3' && voucherAmount > 0) {
      voucherDiscount += voucherAmount
    }

    // D. Prix de vente dégressif par carton (Type 5 — NEW-03: modifie directement le prix unitaire, sans calculer de remise %)
    if (promo.type === 'TYPE_5' && unitPrice > 0 && applicableItems.length > 0) {
      applicableItems.forEach(({ item, idx }) => {
        appliedUnitPrices[idx] = unitPrice
        const qtyUnits = parseInt(item.qty || 1, 10)
        promoItemsSubtotal += unitPrice * qtyUnits
      })
      giftSummary = `Prix de vente dégressif appliqué : ${unitPrice.toFixed(2)} DH TTC / un.`
    }

    // Description lisible du palier appliqué
    const unitLabel = promo.type === 'TYPE_4' ? 'DH TTC' : 'cartons'
    let appliedTierInfo = null
    if (appliedTier) {
      const minTxt = appliedTier.minVal !== undefined ? appliedTier.minVal : appliedTier.threshold
      const maxTxt = (appliedTier.maxVal !== null && appliedTier.maxVal !== undefined) ? ` à ${appliedTier.maxVal}` : '+'
      const perks = []
      if (discountPercent > 0) perks.push(`${discountPercent}% remise`)
      if (freeQuantity > 0) perks.push(`${freeQuantity} carton(s) gratuit(s)`)
      if (voucherAmount > 0) perks.push(`Bon -${voucherAmount} DH`)
      if (unitPrice > 0 && promo.type === 'TYPE_5') perks.push(`Prix: ${unitPrice} DH TTC/un.`)
      appliedTierInfo = `Palier : ${minTxt}${maxTxt} ${unitLabel} → ${perks.join(' + ')}`
    }

    appliedPromotions.push({
      promoId: promo.id,
      name: promo.name,
      type: promo.type,
      targetDisplay,
      conditionReached: promo.type === 'TYPE_4'
        ? `${currentConditionValue.toFixed(2)} DH (Seuil : ${(threshold || 0).toFixed(2)} DH)`
        : `${currentConditionValue} carton(s) (Seuil : ${threshold || 0} cartons)`,
      appliedTierInfo,
      discountPercent,
      giftSummary,
      freeQuantity,
      voucherAmount,
      unitPrice,
      promoItemsSubtotal
    })
  })

  // Total des remises promo sans double comptage (une seule remise % par ligne, sur le prix effectif)
  Object.entries(lineDiscounts).forEach(([idxStr, pct]) => {
    const item = selectedProducts[parseInt(idxStr, 10)]
    if (!item) return
    const effectivePrice = appliedUnitPrices[idxStr] !== undefined ? appliedUnitPrices[idxStr] : parseFloat(item.priceTtc || 0)
    const qty = parseInt(item.qty || 1, 10)
    totalDiscountFromPromos += effectivePrice * qty * (pct / 100)
  })

  return {
    appliedPromotions,
    candidatePromos,
    conflicts,
    lineDiscounts,
    appliedUnitPrices,
    totalDiscountFromPromos,
    freeItems,
    voucherDiscount,
    eligiblePromosCount: appliedPromotions.length,
    selectedPromoStatus
  }
}

/**
 * Construit les lignes cadeaux (0,00 DH TTC) d'une promotion Type 2 pour le palier atteint.
 * Chaque ligne porte en plus unitValueTtc / giftUnits (retirés avant restitution) pour valoriser l'offre.
 */
function buildGiftItems(promo, appliedTier, freeQuantity, applicableItems, productMetaMap, allProducts) {
  const giftItems = []
  let giftSummary = null
  if (promo.type !== 'TYPE_2' || !(freeQuantity > 0)) return { giftItems, giftSummary }

  if (promo.freeItemType === 'SAME_PRODUCT') {
    const src = applicableItems[0]
    const sourceItem = src?.item
    if (sourceItem) {
      giftItems.push({
        productId: sourceItem.productId,
        reference: sourceItem.reference,
        productName: sourceItem.productName,
        qtyGratuit: freeQuantity,
        priceTtc: 0,
        promoId: promo.id,
        promoName: promo.name,
        unitValueTtc: parseFloat(sourceItem.priceTtc || 0),
        giftUnits: freeQuantity * (src.unitsPerBox || 1)
      })
      giftSummary = `${freeQuantity} carton(s) offert(s) de ${sourceItem.productName} (Même réf. ${sourceItem.reference})`
    }
    return { giftItems, giftSummary }
  }

  const findMeta = (ref) => productMetaMap[ref] || allProducts.find(p => p.reference === ref || p.id === ref || p.code === ref) || {}
  const tierGifts = (appliedTier && Array.isArray(appliedTier.freeGifts) && appliedTier.freeGifts.length > 0)
    ? appliedTier.freeGifts.slice(0, 3)
    : null

  const specs = tierGifts
    ? tierGifts.map(g => ({ ref: g.ref, name: g.name, qty: Math.max(1, parseInt(g.qty, 10) || 1) }))
    : (() => {
        const rawGiftRefs = (promo.freeProductRefs && Array.isArray(promo.freeProductRefs) && promo.freeProductRefs.length > 0)
          ? promo.freeProductRefs
          : (promo.freeProductRef ? [promo.freeProductRef] : (promo.freeProductId ? [promo.freeProductId] : []))
        return rawGiftRefs.slice(0, 3).map(gRef => ({
          ref: gRef,
          name: null,
          qty: (promo.freeProductQuantities && promo.freeProductQuantities[gRef] !== undefined)
            ? (parseInt(promo.freeProductQuantities[gRef], 10) || 1)
            : (freeQuantity || 1)
        }))
      })()

  const summaries = []
  specs.forEach(g => {
    const giftMeta = findMeta(g.ref)
    const r = giftMeta.reference || g.ref
    const n = giftMeta.name || g.name || r
    const upb = parseInt(giftMeta.unitsPerBox || giftMeta.unitsPerCarton || 1, 10) || 1
    summaries.push(`${g.qty} ctn ${r}`)
    giftItems.push({
      productId: giftMeta.id || g.ref,
      reference: r,
      productName: n,
      qtyGratuit: g.qty,
      priceTtc: 0,
      promoId: promo.id,
      promoName: promo.name,
      unitValueTtc: parseFloat(giftMeta.priceTtc || giftMeta.unitPriceTtc || 0),
      giftUnits: g.qty * upb
    })
  })
  if (summaries.length > 0) {
    giftSummary = tierGifts
      ? `Cadeaux palier (${appliedTier.minVal}+) : ${summaries.join(' + ')}`
      : `Cadeaux offerts : ${summaries.join(' + ')}`
  }
  return { giftItems, giftSummary }
}
