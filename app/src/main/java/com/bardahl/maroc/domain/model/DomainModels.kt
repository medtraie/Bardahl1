package com.bardahl.maroc.domain.model

enum class UserRole {
    ADMIN, COMMERCIAL
}

enum class OrderStatus(val label: String) {
    DRAFT("Brouillon"),
    VALIDATED("Validé"),
    SENT("Envoyé"),
    DELIVERED("Livré"),
    CANCELLED("Annulé")
}

enum class ClientType(val label: String) {
    DETAIL("Détail"),
    GROS("Grossiste"),
    STATION("Station Service"),
    GARAGE("Garage"),
    INDUSTRIEL("Industriel"),
    FLOTTE("Flotte Automobile")
}

data class User(
    val id: String,
    val email: String,
    val role: UserRole,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val isActive: Boolean = true,
    val avatarUrl: String? = null
)

data class Commercial(
    val id: String,
    val userId: String,
    val name: String,
    val email: String,
    val password: String = "123456",
    val phone: String,
    val matricule: String,
    val city: String,
    val targetMonthlySales: Double = 0.0,
    val currentMonthSales: Double = 0.0,
    val totalOrdersCount: Int = 0,
    val isActive: Boolean = true,
    val sectors: List<String> = emptyList(),
    val regions: List<String> = emptyList(),
    val authorizedMacs: List<String> = emptyList(),
    val isMacFilteringActive: Boolean = true,
    val lastLoginAt: String? = null,
    val lastDeviceModel: String? = null,
    val lastLoginMac: String? = null
)

data class Client(
    val id: String,
    val commercialId: String,
    val companyName: String,
    val ice: String,
    val rc: String,
    val ifCode: String,
    val patente: String,
    val address: String,
    val city: String,
    val phone: String,
    val email: String,
    val clientType: ClientType = ClientType.DETAIL,
    val region: String = "Casablanca-Settat",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isActive: Boolean = true
)

data class Category(
    val id: String,
    val name: String,
    val code: String,
    val description: String? = null
)

data class ProductFamilyInfo(
    val code: String,
    val label: String,
    val icon: String = "📦"
)

object BardahlFamilies {
    val all: List<ProductFamilyInfo> = listOf(
        ProductFamilyInfo("FA0001", "SPECIFIQUES LOCAL", "🛠️"),
        ProductFamilyInfo("FA0004", "DEGRIPPANTS", "💨"),
        ProductFamilyInfo("FA0011", "GRAISSES INDUSTRIE LOCAL", "⚙️"),
        ProductFamilyInfo("FA0012", "GRAISSES INDUSTRIE IMPORT", "🛢️"),
        ProductFamilyInfo("FA0013", "ADDITIFS LOCAL", "🧪"),
        ProductFamilyInfo("FA0014", "ADDITIFS HUILES ET B.V", "🔬"),
        ProductFamilyInfo("FA0015", "ADDITIFS DIESEL", "⛽"),
        ProductFamilyInfo("FA0016", "ADDITIFS ESSENCE", "⚡"),
        ProductFamilyInfo("FA0017", "ADDITIFS TRAITEMENT RADIATEUR", "❄️"),
        ProductFamilyInfo("FA0018", "LIQUIDES DE FREINS", "🛑"),
        ProductFamilyInfo("FA0020", "SPECIFIQUES IMPORT", "📦"),
        ProductFamilyInfo("FA0021", "SAVONS", "🧼"),
        ProductFamilyInfo("FA0022", "ENTRETIEN", "🧽"),
        ProductFamilyInfo("FA0023", "HUILES BOITES DE VITESSES", "⚙️"),
        ProductFamilyInfo("FA0024", "HUILES VOITURES", "🚗"),
        ProductFamilyInfo("FA0025", "LR XCL", "💧"),
        ProductFamilyInfo("FA0026", "LR LOCAL", "🚰"),
        ProductFamilyInfo("FA0027", "LAVE GLACE", "🚘"),
        ProductFamilyInfo("FA0028", "HUILES CAMIONS", "🚛"),
        ProductFamilyInfo("FA0029", "HUILES MOTO 4 TEMPS", "🏍️"),
        ProductFamilyInfo("FA0030", "HUILES MOTO 2 TEMPS", "🛵"),
        ProductFamilyInfo("FA0031", "ENTRETIEN MOTO", "🔧"),
        ProductFamilyInfo("FA0032", "PLV & EMBALLAGES", "🏷️"),
        ProductFamilyInfo("FA0033", "COLLES", "🧴"),
        ProductFamilyInfo("FA0034", "LR LOCAL 20L", "🪣"),
        ProductFamilyInfo("FA0035", "ADBLUE", "🔵"),
        ProductFamilyInfo("FA0036", "LR XCL 20L", "🟦"),
        ProductFamilyInfo("FA0037", "LG250ML", "🧪"),
        ProductFamilyInfo("FA0038", "GRAISSES INDUSTRIE LOCAL VRAC18180", "🏭")
    )

    fun resolve(rawCodeOrLabel: String?): ProductFamilyInfo {
        if (rawCodeOrLabel.isNullOrBlank() || rawCodeOrLabel.equals("null", ignoreCase = true)) {
            return ProductFamilyInfo("FA0015", "ADDITIFS DIESEL", "⛽")
        }
        val clean = rawCodeOrLabel.trim().uppercase()
        all.find { it.code.equals(clean, ignoreCase = true) || it.label.equals(clean, ignoreCase = true) }?.let { return it }
        // Legacy fallback mapping
        return when {
            clean.contains("LUB_AUTO") || clean.contains("HUILE") -> all.first { it.code == "FA0024" }
            clean.contains("ADDITIF") -> all.first { it.code == "FA0015" }
            clean.contains("FLUIDE") || clean.contains("XCL") || clean.contains("LR") -> all.first { it.code == "FA0025" }
            clean.contains("GRAISSE") -> all.first { it.code == "FA0012" }
            clean.contains("AEROSOL") || clean.contains("DEGRIPPANT") -> all.first { it.code == "FA0004" }
            else -> ProductFamilyInfo(clean, clean, "📦")
        }
    }
}

fun parseUnitsPerBox(packaging: String?, explicitUnits: Int? = null): Int {
    if (explicitUnits != null && explicitUnits > 0) return explicitUnits
    val p = packaging?.trim() ?: return 12
    Regex("""^(\d+)\s*[xX]""").find(p)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { if (it > 0) return it }
    Regex("""(?:carton\s*(?:de)?\s*|de\s+)(\d+)""", RegexOption.IGNORE_CASE).find(p)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { if (it > 0) return it }
    Regex("""^(\d+)\s*(?:pcs|un|u\b|pièce|flacon|bidon)""", RegexOption.IGNORE_CASE).find(p)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { if (it > 0) return it }
    Regex("""\b(\d+)\b""").find(p)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { if (it > 0) return it }
    return 12
}

data class Product(
    val id: String,
    val categoryId: String?,
    val code: String,
    val reference: String,
    val name: String,
    val description: String,
    val viscosity: String? = null,
    val volume: String? = null,
    val packaging: String,
    val unitPriceTtc: Double,
    val unitPriceHt: Double = unitPriceTtc / 1.20,
    val tvaRate: Double = 20.0,
    val stockQuantity: Int = 100,
    val imageUrl: String? = null,
    val isActive: Boolean = true,
    val explicitUnitsPerBox: Int? = null
) {
    val unitsPerBox: Int
        get() = parseUnitsPerBox(packaging, explicitUnitsPerBox)
}

data class OrderItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val orderId: String = "",
    val productId: String,
    val productName: String,
    val productReference: String,
    val quantity: Int,
    val freeQuantity: Int = 0,
    val unitPriceTtc: Double,
    val discountPercentage: Double = 0.0,
    val promoTag: String = "",
    val tvaRate: Double = 20.0,
    val unitsPerBox: Int = 12,
    val initialQuantity: Int = quantity,
    val initialFreeQuantity: Int = freeQuantity,
    val isPriceModified: Boolean = false
) {
    val totalTtc: Double
        get() = (unitPriceTtc * quantity) * (1.0 - (discountPercentage / 100.0))
    val totalHt: Double
        get() = totalTtc / (1.0 + (tvaRate / 100.0))
}

data class Order(
    val id: String = java.util.UUID.randomUUID().toString(),
    val orderNumber: String,
    val commercialId: String,
    val commercialName: String = "",
    val clientId: String,
    val clientName: String = "",
    val orderDate: String,
    val status: OrderStatus = OrderStatus.DRAFT,
    val items: List<OrderItem> = emptyList(),
    val paymentMethod: String = "Chèque",
    val modeExpedition: String = "Transport Bardahl",
    val remarque: String = "",
    val promoNote: String = "",
    val remisePercent: Double = 0.0,
    val remiseMontant: Double = 0.0,
    val voucherDiscount: Double = 0.0,
    val totalFreeItems: Int = 0,
    val totalHt: Double = 0.0,
    val totalDiscount: Double = 0.0,
    val totalTva: Double = 0.0,
    val totalTtc: Double = 0.0,
    val signatureUrl: String? = null,
    val observations: String? = null,
    val isSynced: Boolean = true,
    val hasAnormalPrice: Boolean = false
)

enum class PromotionType(val label: String) {
    TYPE_1("Type 1: Cartons → Remise %"),
    TYPE_2("Type 2: Cartons → Remise % + Gratuit"),
    TYPE_3("Type 3: Cartons → Remise % + Bon d'Achat"),
    TYPE_4("Type 4: Montant Famille → Remise %"),
    TYPE_5("Type 5: Cartons → Prix Vente")
}

enum class PromoTargetType {
    FAMILY, PRODUCT
}

enum class FreeItemType {
    SAME_PRODUCT, DIFFERENT_PRODUCT
}

data class TierGift(
    val ref: String,
    val name: String = "",
    val qty: Int = 1
)

data class PromotionTier(
    val threshold: Int = 0,
    val min: Double = threshold.toDouble(),
    val max: Double? = null,
    val discountPercent: Double = 0.0,
    val freeQuantity: Int = 0,
    val freeGifts: List<TierGift> = emptyList(),
    val voucherAmount: Double = 0.0,
    val unitPrice: Double? = null
)

data class Promotion(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val type: PromotionType = PromotionType.TYPE_1,
    val targetType: PromoTargetType = PromoTargetType.FAMILY,
    val targetFamily: String? = null,
    val targetFamilies: List<String> = emptyList(),
    val targetProductId: String? = null,
    val targetProductRef: String? = null,
    val targetProductRefs: List<String> = emptyList(),
    val targetProductName: String? = null,
    val threshold: Double = 10.0,
    val discountPercent: Double = 0.0,
    val hasTiers: Boolean = false,
    val freeItemType: FreeItemType = FreeItemType.SAME_PRODUCT,
    val freeProductId: String? = null,
    val freeProductRef: String? = null,
    val freeProductRefs: List<String> = emptyList(),
    val freeProductQuantities: Map<String, Int> = emptyMap(),
    val freeProductName: String? = null,
    val freeQuantity: Int = 0,
    val tiers: List<PromotionTier> = emptyList(),
    val voucherAmount: Double = 0.0,
    val unitPrice: Double? = null,
    val isActive: Boolean = true,
    val startDate: String = "2026-01-01",
    val endDate: String = "2026-12-31"
)

data class AppliedPromotionInfo(
    val promoId: String,
    val name: String,
    val type: PromotionType,
    val targetDisplay: String,
    val conditionReached: String,
    val discountPercent: Double = 0.0,
    val giftSummary: String? = null,
    val freeQuantity: Int = 0,
    val voucherAmount: Double = 0.0,
    val unitPrice: Double? = null
)

data class DashboardStats(
    val totalOrders: Int = 0,
    val ordersToday: Int = 0,
    val ordersThisMonth: Int = 0,
    val totalRevenueTtc: Double = 0.0,
    val activeClientsCount: Int = 0,
    val activeProductsCount: Int = 0
)

data class CompanySettings(
    val companyName: String = "BARDAHL MAGHREB S.A",
    val logoUrl: String = "",
    val address: String = "Casablanca, Maroc",
    val phone: String = "+212 5 22 00 00 00",
    val email: String = "contact@bardahl.ma",
    val ice: String = "001524389000045",
    val rc: String = "123456",
    val ifCode: String = "9876543",
    val patente: String = "456789",
    val tvaDefault: Double = 20.0
)

enum class DevisStatus(val label: String) {
    EN_ATTENTE("En Attente"),
    VALIDE("Validé"),
    CONVERTI("Converti"),
    EXPIRE("Expiré")
}

data class Devis(
    val id: String = java.util.UUID.randomUUID().toString(),
    val devisNumber: String,
    val commercialId: String,
    val commercialName: String = "",
    val commercialEmail: String = "",
    val clientId: String,
    val clientName: String = "",
    val clientIce: String = "",
    val clientCity: String = "",
    val clientAddress: String = "",
    val clientPhone: String = "",
    val date: String,
    val validityDate: String = "",
    val status: DevisStatus = DevisStatus.EN_ATTENTE,
    val items: List<OrderItem> = emptyList(),
    val paymentMethod: String = "Chèque",
    val modeExpedition: String = "Transport Bardahl",
    val remarque: String = "",
    val promoNote: String? = null,
    val remisePercent: Double = 0.0,
    val remiseMontant: Double = 0.0,
    val voucherDiscount: Double = 0.0,
    val totalFreeItems: Int = 0,
    val totalHt: Double = 0.0,
    val totalDiscount: Double = 0.0,
    val totalTva: Double = 0.0,
    val totalTtc: Double = 0.0,
    val convertedOrderNumber: String? = null,
    val convertedOrderId: String? = null,
    val convertedAt: String? = null
)

data class AuthorizedDevice(
    val id: String = java.util.UUID.randomUUID().toString(),
    val commercialId: String,
    val macAddress: String,
    val deviceName: String = "Appareil Android",
    val deviceModel: String = "",
    val isActive: Boolean = true,
    val addedAt: String = "",
    val lastUsedAt: String = ""
)

data class MacSecurityLog(
    val id: String = java.util.UUID.randomUUID().toString(),
    val commercialId: String,
    val commercialName: String,
    val attemptedMac: String,
    val deviceModel: String,
    val timestamp: String,
    val status: String = "BLOCKED",
    val reason: String = "Appareil non enregistré"
)
