package com.bardahl.maroc.data.remote

import com.bardahl.maroc.data.MoroccanRegionsRepository
import com.bardahl.maroc.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SupabaseService(
    private val baseUrl: String = "https://uoknnkrphtlsmvrdkeov.supabase.co/rest/v1",
    private val apiKey: String = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InVva25ua3JwaHRsc212cmRrZW92Iiwicm9sZSI6InNlcnZpY2Vfcm9sZSIsImlhdCI6MTc4NTg3ODA2OCwiZXhwIjoyMTAxNDU0MDY4fQ.iN0xqCHWT_ZeqUAIuxwgJ0_AsVmKLPgVlj87mc3YX4s"
) {

    private var cachedCommercialsList: List<Commercial>? = null

    suspend fun getCachedCommercials(): List<Commercial> {
        val cached = cachedCommercialsList
        if (cached != null && cached.isNotEmpty()) return cached
        val fresh = fetchCommercials()
        if (fresh.isNotEmpty()) {
            cachedCommercialsList = fresh
        }
        return fresh
    }

    private fun getConnection(endpoint: String, method: String = "GET"): HttpURLConnection {
        val url = URL("$baseUrl/$endpoint")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.setRequestProperty("apikey", apiKey)
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Prefer", "return=representation")
        conn.useCaches = false
        conn.setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate")
        conn.setRequestProperty("Pragma", "no-cache")
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        return conn
    }

    /**
     * PROMO-ALL-02 / PROMO-MOB-01 : chargement des familles administrables (table product_families,
     * repli sur categories) — même source que dbGetProductFamilies() côté Web.
     */
    suspend fun fetchProductFamilies(): List<ProductFamilyInfo> = withContext(Dispatchers.IO) {
        val result = mutableListOf<ProductFamilyInfo>()
        try {
            val conn = getConnection("product_families?select=*&order=sort_order.asc")
            if (conn.responseCode == 200) {
                val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val code = o.optStringOrNull("code") ?: continue
                    result.add(ProductFamilyInfo(code, o.optStringOrNull("label") ?: o.optStringOrNull("name") ?: code, o.optStringOrNull("icon") ?: "🏷️", o.optStringOrNull("id") ?: ""))
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
        if (result.isEmpty()) {
            try {
                val conn = getConnection("categories?select=*&order=created_at.asc")
                if (conn.responseCode == 200) {
                    val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val code = o.optStringOrNull("code") ?: continue
                        result.add(ProductFamilyInfo(code, o.optStringOrNull("name") ?: code, o.optStringOrNull("icon_name") ?: "🏷️", o.optStringOrNull("id") ?: ""))
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }
        if (result.isNotEmpty()) BardahlFamilies.setActive(result)
        return@withContext result
    }

    suspend fun fetchProducts(): List<Product> = withContext(Dispatchers.IO) {
        try {
            try { fetchProductFamilies() } catch (_: Exception) {}
            // Jointure catégorie (identique Web : specs.category || specs.family || category.code || category.name || category_id)
            var conn = getConnection("products?select=*,category:categories(*)&limit=1000")
            if (conn.responseCode != 200) {
                conn = getConnection("products?select=*&limit=1000")
            }
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                val list = mutableListOf<Product>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val rawPackaging = if (!obj.isNull("packaging")) obj.optString("packaging", "Carton de 12").ifBlank { "Carton de 12" } else "Carton de 12"
                    var specsObj: JSONObject? = null
                    if (!obj.isNull("technical_specs")) {
                        val rawSpecs = obj.opt("technical_specs")
                        specsObj = when (rawSpecs) {
                            is JSONObject -> rawSpecs
                            is String -> try { JSONObject(rawSpecs) } catch (_: Exception) { null }
                            else -> null
                        }
                    }
                    val specsUnits = specsObj?.optInt("unitsPerBox", 0)?.takeIf { it > 0 }
                        ?: (if (!obj.isNull("units_per_box")) obj.optInt("units_per_box", 0).takeIf { it > 0 } else null)
                    val resolvedUnitsPerBox = parseUnitsPerBox(rawPackaging, specsUnits)

                    val legacyCat = if (!obj.isNull("category_id")) obj.optString("category_id", "").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } else null
                    val specsFam = specsObj?.optString("category", "")?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                        ?: specsObj?.optString("family", "")?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    val joinedCat = obj.optJSONObject("category")?.let { c -> c.optStringOrNull("code") ?: c.optStringOrNull("name") }
                    val finalFamily = specsFam ?: joinedCat ?: legacyCat ?: "FA0015"

                    val cleanViscosity = if (!obj.isNull("viscosity")) obj.optString("viscosity", "").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } else null
                    val cleanVolume = if (!obj.isNull("volume")) obj.optString("volume", "").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } else null

                    list.add(
                        Product(
                            id = obj.getString("id"),
                            categoryId = finalFamily,
                            code = obj.optString("code", obj.optString("reference", "P-${i + 1}")),
                            reference = obj.optString("reference", "REF-${i + 1}"),
                            name = obj.getString("name"),
                            description = if (!obj.isNull("description")) obj.optString("description", "") else "",
                            viscosity = cleanViscosity,
                            volume = cleanVolume,
                            packaging = rawPackaging,
                            unitPriceTtc = obj.optDouble("unit_price_ttc", 100.0),
                            stockQuantity = obj.optInt("stock_quantity", 100),
                            isActive = obj.optBoolean("is_active", true),
                            explicitUnitsPerBox = resolvedUnitsPerBox
                        )
                    )
                }
                return@withContext list
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext emptyList()
    }

    suspend fun postProduct(product: Product): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("products", "POST")
            conn.doOutput = true
            val unitsPerBox = product.unitsPerBox.coerceAtLeast(1)
            val familyCode = product.categoryId?.takeIf { it.isNotBlank() } ?: "FA0015"
            val specs = JSONObject().apply {
                put("unitsPerBox", unitsPerBox)
                put("category", familyCode)
                put("family", familyCode)
            }
            val json = JSONObject().apply {
                put("code", product.code.ifBlank { product.reference })
                put("reference", product.reference)
                put("name", product.name)
                put("description", product.description)
                put("packaging", product.packaging.ifBlank { "Carton de $unitsPerBox" })
                put("unit_price_ttc", product.unitPriceTtc)
                put("tva_rate", 20)
                put("stock_quantity", product.stockQuantity)
                put("is_active", product.isActive)
                put("technical_specs", specs.toString())
            }
            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun updateProduct(product: Product): Boolean = withContext(Dispatchers.IO) {
        try {
            val unitsPerBox = product.unitsPerBox.coerceAtLeast(1)
            val familyCode = product.categoryId?.takeIf { it.isNotBlank() } ?: "FA0015"
            val specs = JSONObject().apply {
                put("unitsPerBox", unitsPerBox)
                put("category", familyCode)
                put("family", familyCode)
            }
            val json = JSONObject().apply {
                put("code", product.code.ifBlank { product.reference })
                put("reference", product.reference)
                put("name", product.name)
                put("description", product.description)
                put("packaging", product.packaging.ifBlank { "Carton de $unitsPerBox" })
                put("unit_price_ttc", product.unitPriceTtc)
                put("tva_rate", 20)
                put("stock_quantity", product.stockQuantity)
                put("is_active", product.isActive)
                put("technical_specs", specs.toString())
            }
            val endpoint = if (product.id.contains("-")) {
                "products?id=eq.${product.id}"
            } else {
                "products?reference=eq.${product.reference}"
            }
            val conn = getConnection(endpoint, "PATCH")
            conn.doOutput = true
            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            val ok = conn.responseCode in 200..299
            if (!ok && product.reference.isNotBlank()) {
                val fallbackConn = getConnection("products?reference=eq.${product.reference}", "PATCH")
                fallbackConn.doOutput = true
                fallbackConn.outputStream.bufferedWriter().use { it.write(json.toString()) }
                return@withContext fallbackConn.responseCode in 200..299
            }
            return@withContext ok
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun deleteProduct(product: Product): Boolean = withContext(Dispatchers.IO) {
        try {
            val endpoint = if (product.id.contains("-")) {
                "products?id=eq.${product.id}"
            } else {
                "products?reference=eq.${product.reference}"
            }
            val conn = getConnection(endpoint, "DELETE")
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun fetchClients(commercialId: String? = null): List<Client> = withContext(Dispatchers.IO) {
        val list = mutableListOf<Client>()
        try {
            var offset = 0
            val limit = 1000
            var hasMore = true
            while (hasMore) {
                val endpoint = if (commercialId != null) {
                    "clients?commercial_id=eq.$commercialId&limit=$limit&offset=$offset"
                } else {
                    "clients?select=*&limit=$limit&offset=$offset"
                }
                val conn = getConnection(endpoint)
                if (conn.responseCode == 200) {
                    val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                    val jsonArray = JSONArray(jsonStr)
                    val count = jsonArray.length()
                    if (count == 0) {
                        hasMore = false
                        break
                    }
                    for (i in 0 until count) {
                        val obj = jsonArray.getJSONObject(i)
                        val rawType = obj.optString("client_type", "garage").lowercase()
                        val cType = when (rawType) {
                            "station" -> ClientType.STATION
                            "flotte", "fleet" -> ClientType.FLOTTE
                            "grossiste" -> ClientType.GROS
                            "industriel" -> ClientType.INDUSTRIEL
                            else -> ClientType.GARAGE
                        }
                        val rawPatente = obj.optString("patente", "")
                        val cityStr = obj.optString("city", "Casablanca")
                        val resolvedRegion = if (rawPatente.isNotBlank() && rawPatente != "0" && rawPatente != "-") {
                            rawPatente
                        } else {
                            com.bardahl.maroc.data.MoroccanRegionsRepository.getRegionForCity(cityStr)
                        }
                        list.add(
                            Client(
                                id = obj.getString("id"),
                                commercialId = obj.optString("commercial_id", ""),
                                companyName = obj.optString("company_name", "Client"),
                                ice = obj.optString("ice", "000000000000000"),
                                rc = obj.optString("rc", ""),
                                ifCode = obj.optString("if_code", ""),
                                patente = rawPatente,
                                address = obj.optString("address", "Casablanca"),
                                city = cityStr,
                                region = resolvedRegion,
                                phone = obj.optString("phone", "+212 5 22 00 00 00"),
                                email = obj.optString("email", ""),
                                clientType = cType
                            )
                        )
                    }
                    if (count < limit) {
                        hasMore = false
                    } else {
                        offset += limit
                    }
                } else {
                    hasMore = false
                }
            }
            return@withContext list
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext list
    }

    suspend fun postClient(client: Client): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("clients", "POST")
            conn.doOutput = true
            val json = JSONObject().apply {
                put("id", client.id)
                put("commercial_id", client.commercialId.ifBlank { "c8888888-8888-8888-8888-888888888888" })
                put("company_name", client.companyName)
                put("ice", client.ice)
                put("rc", client.rc)
                put("if_code", client.ifCode)
                put("patente", client.region.ifBlank { client.patente })
                put("address", client.address)
                put("city", client.city)
                put("phone", client.phone)
                put("email", client.email)
                put("client_type", client.clientType.name.lowercase())
            }
            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun updateClient(client: Client): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("clients?id=eq.${client.id}", "PATCH")
            conn.doOutput = true
            val json = JSONObject().apply {
                put("company_name", client.companyName)
                put("ice", client.ice)
                put("rc", client.rc)
                put("if_code", client.ifCode)
                put("patente", client.region.ifBlank { client.patente })
                put("address", client.address)
                put("city", client.city)
                put("phone", client.phone)
                put("email", client.email)
                put("client_type", client.clientType.name.lowercase())
            }
            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun deleteClient(id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("clients?id=eq.$id", "DELETE")
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun fetchCommercials(): List<Commercial> = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("commercials?select=*")
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                val list = mutableListOf<Commercial>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val rawCityStr = obj.optString("city", "Casablanca")
                    val isInactive = rawCityStr.contains("Statut: INACTIF", ignoreCase = true) || rawCityStr.contains("[Status: INACTIVE]", ignoreCase = true)
                    val cleanCity = rawCityStr.replace(Regex("""\|\s*Statut:\s*\w+""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\[Status:\s*\w+\]""", RegexOption.IGNORE_CASE), "").trim()

                    var sectorStr = cleanCity
                    var regionList = emptyList<String>()

                    if (cleanCity.contains("| Régions:")) {
                        val parts = cleanCity.split("| Régions:")
                        sectorStr = parts[0].trim()
                        regionList = parts[1].split(",").map { it.trim() }.filter { it.isNotBlank() }
                    } else if (cleanCity.contains("[Régions:")) {
                        val match = Regex("""\[Régions:(.*?)\]""").find(cleanCity)
                        if (match != null) {
                            regionList = match.groupValues[1].split(",").map { it.trim() }.filter { it.isNotBlank() }
                            sectorStr = cleanCity.replace(Regex("""\[Régions:.*?\]"""), "").trim()
                        }
                    }

                    val sectorList = sectorStr.split(",").map { it.trim() }.filter { it.isNotBlank() }

                    // Register custom regions found into MoroccanRegionsRepository if not present
                    regionList.forEach { rName ->
                        if (MoroccanRegionsRepository.getAllRegions().none { it.name.equals(rName, ignoreCase = true) }) {
                            MoroccanRegionsRepository.addCustomRegion(rName, sectorList)
                        }
                    }

                    list.add(
                        Commercial(
                            id = obj.getString("id"),
                            userId = obj.optString("user_id", "00000000-0000-0000-0000-000000000000"),
                            name = obj.optString("name", "Commercial ${obj.optString("matricule", "COM")}"),
                            email = obj.optString("email", ""),
                            password = obj.optString("password", "123456").ifBlank { "123456" },
                            phone = obj.optString("phone", "+212 6 00 00 00 00"),
                            matricule = obj.optString("matricule", "COMM-001"),
                            city = sectorStr,
                            targetMonthlySales = obj.optDouble("target_monthly_sales", 150000.0),
                            currentMonthSales = obj.optDouble("current_month_sales", 0.0),
                            totalOrdersCount = obj.optInt("total_orders_count", 0),
                            isActive = !isInactive,
                            sectors = if (sectorList.isNotEmpty()) sectorList else listOf("Casablanca"),
                            regions = regionList
                        )
                    )
                }
                return@withContext list
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext emptyList()
    }

    suspend fun postCommercial(commercial: Commercial): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("commercials", "POST")
            conn.doOutput = true
            val statusTag = if (commercial.isActive) "ACTIF" else "INACTIF"
            val cityPayload = if (commercial.regions.isNotEmpty()) {
                "${commercial.sectors.joinToString(", ")} | Régions: ${commercial.regions.joinToString(", ")} | Statut: $statusTag"
            } else {
                "${commercial.city} | Statut: $statusTag"
            }
            val json = JSONObject().apply {
                put("id", commercial.id)
                put("name", commercial.name)
                put("email", commercial.email)
                put("password", commercial.password)
                put("phone", commercial.phone)
                put("matricule", commercial.matricule)
                put("city", cityPayload)
                put("target_monthly_sales", commercial.targetMonthlySales)
                put("current_month_sales", commercial.currentMonthSales)
                put("total_orders_count", commercial.totalOrdersCount)
            }
            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun updateCommercial(commercial: Commercial): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("commercials?id=eq.${commercial.id}", "PATCH")
            conn.doOutput = true
            val statusTag = if (commercial.isActive) "ACTIF" else "INACTIF"
            val cityPayload = if (commercial.regions.isNotEmpty()) {
                "${commercial.sectors.joinToString(", ")} | Régions: ${commercial.regions.joinToString(", ")} | Statut: $statusTag"
            } else {
                "${commercial.city} | Statut: $statusTag"
            }
            val json = JSONObject().apply {
                put("name", commercial.name)
                put("email", commercial.email)
                put("password", commercial.password)
                put("phone", commercial.phone)
                put("matricule", commercial.matricule)
                put("city", cityPayload)
                put("target_monthly_sales", commercial.targetMonthlySales)
            }
            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun deleteCommercial(id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            // First detach clients and orders to prevent foreign key errors
            try {
                val connClients = getConnection("clients?commercial_id=eq.$id", "PATCH")
                connClients.doOutput = true
                connClients.outputStream.bufferedWriter().use { it.write("{\"commercial_id\":null}") }
                connClients.responseCode
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                val connOrders = getConnection("orders?commercial_id=eq.$id", "PATCH")
                connOrders.doOutput = true
                connOrders.outputStream.bufferedWriter().use { it.write("{\"commercial_id\":null}") }
                connOrders.responseCode
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val conn = getConnection("commercials?id=eq.$id", "DELETE")
            return@withContext conn.responseCode in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun fetchOrders(): List<Order> = withContext(Dispatchers.IO) {
        try {
            val commercialsList = getCachedCommercials()
            val commercialsMap = commercialsList.associateBy { it.id }

            var conn = getConnection("orders?select=*,client:client_id(id,company_name,city,ice)&order=created_at.desc")
            if (conn.responseCode != 200) {
                conn = getConnection("orders?select=*&order=created_at.desc")
            }
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                val list = mutableListOf<Order>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val rawStatus = obj.optString("status", "draft").uppercase()
                    val st = when (rawStatus) {
                        "VALIDATED" -> OrderStatus.VALIDATED
                        "SENT" -> OrderStatus.SENT
                        "DELIVERED" -> OrderStatus.DELIVERED
                        "CANCELLED" -> OrderStatus.CANCELLED
                        else -> OrderStatus.DRAFT
                    }
                    val cId = obj.optString("client_id", "")
                    val commId = obj.optString("commercial_id", "")

                    val commObj = commercialsMap[commId]

                    val obs = obj.optString("observations", "")
                    var parsedItems = mutableListOf<OrderItem>()
                    var parsedPayment = "Chèque"
                    var parsedExpedition = "Transport Bardahl"
                    var parsedRemarque = ""
                    var parsedPromoNote = ""
                    var parsedSelectedPromoId = "AUTO"
                    var parsedRemisePercent = 0.0
                    var parsedRemiseMontant = 0.0
                    var parsedVoucherDiscount = 0.0
                    var customClientName = ""
                    var customClientCity = ""
                    var customClientIce = ""
                    var customCommName = ""
                    var customCommEmail = ""

                    if (obs.trim().startsWith("{") && obs.trim().endsWith("}")) {
                        try {
                            val obsJson = JSONObject(obs.trim())
                            parsedPayment = obsJson.optString("paymentMethod", "Chèque")
                            parsedExpedition = obsJson.optString("modeExpedition", "Transport Bardahl")
                            parsedRemarque = obsJson.optString("remarque", "")
                            parsedPromoNote = obsJson.optString("promoNote", "")
                            parsedSelectedPromoId = obsJson.optString("selectedPromoId", "AUTO").ifBlank { "AUTO" }
                            parsedRemisePercent = obsJson.optDouble("remisePercent", 0.0)
                            parsedRemiseMontant = obsJson.optDouble("remiseMontant", 0.0)
                            parsedVoucherDiscount = obsJson.optDouble("voucherDiscount", 0.0)
                            customClientName = obsJson.optString("clientName", "")
                            customClientCity = obsJson.optString("clientCity", "")
                            customClientIce = obsJson.optString("clientIce", "")
                            customCommName = obsJson.optString("commercialName", "")
                            customCommEmail = obsJson.optString("commercialEmail", "")

                            val itemsArr = obsJson.optJSONArray("items")
                            if (itemsArr != null) {
                                for (j in 0 until itemsArr.length()) {
                                    val itemObj = itemsArr.getJSONObject(j)
                                    parsedItems.add(
                                        OrderItem(
                                            productId = itemObj.optString("productId", "la1"),
                                            productName = itemObj.optString("productName", "Produit Bardahl"),
                                            productReference = itemObj.optString("reference", itemObj.optString("productReference", "34131")),
                                            quantity = itemObj.optInt("qty", itemObj.optInt("quantity", 1)),
                                            freeQuantity = itemObj.optInt("qtyGratuit", itemObj.optInt("freeQuantity", 0)),
                                            unitPriceTtc = itemObj.optDouble("priceTtc", itemObj.optDouble("unitPriceTtc", 0.0)),
                                            discountPercentage = itemObj.optDouble("discountPercentage", itemObj.optDouble("remise", 0.0)),
                                            unitsPerBox = itemObj.optInt("unitsPerBox", itemObj.optInt("unitsPerCarton", 12)),
                                            isPriceModified = itemObj.optBoolean("isPriceModified", false),
                                            promoTag = itemObj.optString("promoTag", "")
                                        )
                                    )
                                }
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    } else {
                        parsedPayment = when {
                            obs.contains("Carte Bancaire", ignoreCase = true) -> "Carte Bancaire"
                            obs.contains("Espèces", ignoreCase = true) -> "Espèces"
                            obs.contains("Virement", ignoreCase = true) -> "Virement"
                            else -> "Chèque"
                        }
                        parsedExpedition = when {
                            obs.contains("Client Récupère", ignoreCase = true) -> "Client Récupère"
                            obs.contains("Transporteur Privé", ignoreCase = true) -> "Transporteur Privé"
                            else -> "Transport Bardahl"
                        }
                        parsedRemarque = obs
                    }

                    val isAdminOrder = commId == "e7fa1dfe-4bfc-49fb-82a6-142e4724942c" ||
                            customCommName.contains("Admin", ignoreCase = true) ||
                            customCommName.contains("Direction", ignoreCase = true) ||
                            customCommEmail.contains("bardahl@gmail.com", ignoreCase = true) ||
                            obs.contains("bardahl@gmail.com", ignoreCase = true)

                    val joinedClient = obj.optJSONObject("client")
                    val joinedClientName = joinedClient?.optString("company_name", "")?.takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
                    val joinedClientCity = joinedClient?.optString("city", "")?.takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()
                    val joinedClientIce = joinedClient?.optString("ice", "")?.takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()

                    val clientName = when {
                        customClientName.isNotBlank() -> customClientName
                        joinedClientName.isNotBlank() -> joinedClientName
                        else -> "Client Bardahl"
                    }
                    val resolvedClientCity = customClientCity.ifBlank { joinedClientCity }
                    val resolvedClientIce = customClientIce.ifBlank { joinedClientIce }
                    val commName = if (isAdminOrder) {
                        "Créé par Administrateur"
                    } else if (customCommName.isNotBlank()) {
                        customCommName
                    } else {
                        commObj?.name ?: "Commercial Bardahl"
                    }

                    val resolvedCommId = if (isAdminOrder) {
                        "e7fa1dfe-4bfc-49fb-82a6-142e4724942c"
                    } else if (commId.isNotBlank()) {
                        commId
                    } else if (commObj != null) {
                        commObj.id
                    } else {
                        commercialsList.find { it.name.equals(customCommName, ignoreCase = true) || (customCommEmail.isNotBlank() && it.email.equals(customCommEmail, ignoreCase = true)) }?.id ?: ""
                    }

                    val totalFreeUnits = parsedItems.sumOf { it.freeQuantity }
                    var hasAnormal = false
                    try {
                        if (obs.trim().startsWith("{") && obs.trim().endsWith("}")) {
                            hasAnormal = JSONObject(obs.trim()).optBoolean("hasAnormalPrice", false)
                        }
                    } catch (_: Exception) {}

                    list.add(
                        Order(
                            id = obj.getString("id"),
                            orderNumber = obj.optString("order_number", "BC-2026-0000"),
                            commercialId = resolvedCommId,
                            commercialName = commName,
                            clientId = cId,
                            clientName = clientName,
                            clientCity = resolvedClientCity,
                            clientIce = resolvedClientIce,
                            orderDate = obj.optString("order_date", "2026-08-10").take(10),
                            status = st,
                            items = parsedItems,
                            paymentMethod = parsedPayment,
                            modeExpedition = parsedExpedition,
                            remarque = parsedRemarque,
                            promoNote = parsedPromoNote,
                            selectedPromoId = parsedSelectedPromoId,
                            remisePercent = parsedRemisePercent,
                            remiseMontant = parsedRemiseMontant,
                            voucherDiscount = parsedVoucherDiscount,
                            totalFreeItems = totalFreeUnits,
                            totalHt = obj.optDouble("total_ht", 0.0),
                            totalDiscount = obj.optDouble("total_discount", 0.0),
                            totalTva = obj.optDouble("total_tva", 0.0),
                            totalTtc = obj.optDouble("total_ttc", 0.0),
                            observations = obs,
                            isSynced = true,
                            hasAnormalPrice = hasAnormal
                        )
                    )
                }
                return@withContext list
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext emptyList()
    }

    suspend fun postOrder(order: Order): Boolean = withContext(Dispatchers.IO) {
        try {
            // 1. Resolve valid commercial UUID
            var commId = order.commercialId.trim()
            val isAdmin = commId == "e7fa1dfe-4bfc-49fb-82a6-142e4724942c" ||
                    order.commercialName.contains("Admin", ignoreCase = true) ||
                    order.commercialName.contains("Direction", ignoreCase = true)

            if (isAdmin) {
                commId = "e7fa1dfe-4bfc-49fb-82a6-142e4724942c"
            } else if (commId.isBlank() || commId == "11111111-1111-1111-1111-111111111111" || !commId.contains("-")) {
                val comms = fetchCommercials()
                commId = comms.find { it.name.contains(order.commercialName, ignoreCase = true) }?.id
                    ?: comms.firstOrNull()?.id
                    ?: "b7593f2a-0dab-4281-acc7-6c404a27511a"
            }

            // 2. Resolve valid client UUID
            var cId = order.clientId.trim()
            if (cId.isBlank() || cId.startsWith("c") || !cId.contains("-")) {
                val clients = fetchClients()
                val matchedClient = clients.find { it.companyName.equals(order.clientName, ignoreCase = true) || it.id == cId }
                cId = matchedClient?.id ?: clients.firstOrNull()?.id ?: "443e06e8-8eff-4dbd-86f1-7fae0f4f936c"
            }

            val conn = getConnection("orders", "POST")
            conn.doOutput = true

            // Build structured observations JSON containing all items and order metadata
            val itemsJsonArr = JSONArray()
            order.items.forEach { item ->
                val itemObj = JSONObject().apply {
                    put("productId", item.productId)
                    put("productName", item.productName)
                    put("reference", item.productReference)
                    put("qty", item.quantity)
                    put("qtyGratuit", item.freeQuantity)
                    put("priceTtc", item.unitPriceTtc)
                    put("discountPercentage", item.discountPercentage)
                    put("unitsPerBox", item.unitsPerBox)
                    put("isPriceModified", item.isPriceModified)
                    put("promoTag", item.promoTag)
                }
                itemsJsonArr.put(itemObj)
            }

            val finalCommName = if (isAdmin) "Créé par Administrateur" else order.commercialName
            val obsJson = JSONObject().apply {
                put("items", itemsJsonArr)
                put("paymentMethod", order.paymentMethod)
                put("modeExpedition", order.modeExpedition)
                put("remarque", order.remarque)
                put("promoNote", order.promoNote)
                put("selectedPromoId", order.selectedPromoId)
                put("remisePercent", order.remisePercent)
                put("remiseMontant", order.remiseMontant)
                put("voucherDiscount", order.voucherDiscount)
                put("commercialName", finalCommName)
                if (isAdmin) {
                    put("commercialEmail", "bardahl@gmail.com")
                }
                put("clientName", order.clientName)
                put("clientCity", order.clientCity)
                put("clientIce", order.clientIce)
                put("hasAnormalPrice", order.hasAnormalPrice)
            }

            val json = JSONObject().apply {
                if (order.id.length == 36 && order.id.count { it == '-' } == 4) {
                    put("id", order.id)
                }
                put("order_number", order.orderNumber)
                put("commercial_id", commId)
                put("client_id", cId)
                put("status", order.status.name.lowercase())
                put("order_date", order.orderDate.take(10))
                put("total_ht", order.totalHt)
                put("total_discount", order.totalDiscount)
                put("total_tva", order.totalTva)
                put("total_ttc", order.totalTtc)
                put("observations", obsJson.toString())
                put("is_synced", true)
            }

            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            val code = conn.responseCode
            return@withContext code in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun updateOrder(order: Order): Boolean = withContext(Dispatchers.IO) {
        try {
            var commId = order.commercialId.trim()
            val isAdmin = commId == "e7fa1dfe-4bfc-49fb-82a6-142e4724942c" ||
                    order.commercialName.contains("Admin", ignoreCase = true) ||
                    order.commercialName.contains("Direction", ignoreCase = true)

            if (isAdmin) {
                commId = "e7fa1dfe-4bfc-49fb-82a6-142e4724942c"
            }

            var cId = order.clientId.trim()
            if (cId.isBlank() || cId.startsWith("c") || !cId.contains("-")) {
                val clients = fetchClients()
                val matchedClient = clients.find { it.companyName.equals(order.clientName, ignoreCase = true) || it.id == cId }
                cId = matchedClient?.id ?: clients.firstOrNull()?.id ?: "443e06e8-8eff-4dbd-86f1-7fae0f4f936c"
            }

            val conn = getConnection("orders?order_number=eq.${order.orderNumber}", "PATCH")
            conn.doOutput = true

            val itemsJsonArr = JSONArray()
            order.items.forEach { item ->
                val itemObj = JSONObject().apply {
                    put("productId", item.productId)
                    put("productName", item.productName)
                    put("reference", item.productReference)
                    put("qty", item.quantity)
                    put("qtyGratuit", item.freeQuantity)
                    put("priceTtc", item.unitPriceTtc)
                    put("discountPercentage", item.discountPercentage)
                    put("unitsPerBox", item.unitsPerBox)
                    put("isPriceModified", item.isPriceModified)
                    put("promoTag", item.promoTag)
                }
                itemsJsonArr.put(itemObj)
            }

            val finalCommName = if (isAdmin) "Créé par Administrateur" else order.commercialName
            val obsJson = JSONObject().apply {
                put("items", itemsJsonArr)
                put("paymentMethod", order.paymentMethod)
                put("modeExpedition", order.modeExpedition)
                put("remarque", order.remarque)
                put("promoNote", order.promoNote)
                put("selectedPromoId", order.selectedPromoId)
                put("remisePercent", order.remisePercent)
                put("remiseMontant", order.remiseMontant)
                put("voucherDiscount", order.voucherDiscount)
                put("commercialName", finalCommName)
                put("totalFreeItems", order.totalFreeItems)
                if (isAdmin) {
                    put("commercialEmail", "bardahl@gmail.com")
                }
                put("clientName", order.clientName)
                put("clientCity", order.clientCity)
                put("clientIce", order.clientIce)
                put("hasAnormalPrice", order.hasAnormalPrice)
            }

            val statusStr = if (order.status == OrderStatus.VALIDATED) "validated" else "draft"
            val json = JSONObject().apply {
                put("commercial_id", commId)
                put("client_id", cId)
                put("status", statusStr)
                put("total_ht", order.totalHt)
                put("total_discount", order.totalDiscount)
                put("total_tva", order.totalTva)
                put("total_ttc", order.totalTtc)
                put("observations", obsJson.toString())
                put("is_synced", true)
            }

            conn.outputStream.bufferedWriter().use { it.write(json.toString()) }
            val code = conn.responseCode
            return@withContext code in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun fetchPromotions(): List<Promotion> = withContext(Dispatchers.IO) {
        val list = mutableListOf<Promotion>()
        try { fetchProductFamilies() } catch (_: Exception) {}
        try {
            val conn = getConnection("promotions?select=*&is_active=eq.true&order=created_at.desc")
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val rawType = obj.optString("type", "TYPE_1")
                    val pType = when (rawType) {
                        "TYPE_2" -> PromotionType.TYPE_2
                        "TYPE_3" -> PromotionType.TYPE_3
                        "TYPE_4" -> PromotionType.TYPE_4
                        "TYPE_5" -> PromotionType.TYPE_5
                        else -> PromotionType.TYPE_1
                    }

                    val rawTargetType = obj.optString("target_type", "FAMILY")
                    val tTargetType = if (rawTargetType.equals("PRODUCT", ignoreCase = true)) PromoTargetType.PRODUCT else PromoTargetType.FAMILY

                    val rawFreeItemType = obj.optString("free_item_type", "SAME_PRODUCT")
                    val fFreeItemType = if (rawFreeItemType.equals("DIFFERENT_PRODUCT", ignoreCase = true)) FreeItemType.DIFFERENT_PRODUCT else FreeItemType.SAME_PRODUCT

                    val tiersList = mutableListOf<PromotionTier>()
                    val tiersArr = obj.optJSONArray("tiers")
                    if (tiersArr != null) {
                        for (t in 0 until tiersArr.length()) {
                            val tObj = tiersArr.getJSONObject(t)
                            // NEW-02: Web sauvegarde "min" sans forcément "threshold". On lit "min" en priorité !
                            val parsedMin = if (tObj.has("min") && !tObj.isNull("min")) tObj.optDouble("min", Double.NaN) else Double.NaN
                            val parsedTh = if (tObj.has("threshold") && !tObj.isNull("threshold")) tObj.optInt("threshold", -1) else -1
                            val finalMin = when {
                                !parsedMin.isNaN() -> parsedMin
                                parsedTh >= 0 -> parsedTh.toDouble()
                                else -> 1.0
                            }
                            val finalThreshold = if (parsedTh >= 0) parsedTh else finalMin.toInt()

                            // NEW-05: Lecture des cadeaux attribués à ce palier (max 3 références)
                            val tierGifts = mutableListOf<TierGift>()
                            val fgArr = tObj.optJSONArray("freeGifts")
                            if (fgArr != null) {
                                for (gIdx in 0 until minOf(3, fgArr.length())) {
                                    val gObj = fgArr.optJSONObject(gIdx) ?: continue
                                    val gRef = gObj.optString("ref", "").trim()
                                    if (gRef.isNotBlank()) {
                                        tierGifts.add(
                                            TierGift(
                                                ref = gRef,
                                                name = gObj.optString("name", gRef),
                                                qty = maxOf(1, gObj.optInt("qty", 1))
                                            )
                                        )
                                    }
                                }
                            }
                            val rawTierFreeQty = tObj.optInt("freeQuantity", tObj.optInt("free_quantity", 0))
                            val effectiveTierFreeQty = if (tierGifts.isNotEmpty()) tierGifts.sumOf { it.qty } else rawTierFreeQty

                            tiersList.add(
                                PromotionTier(
                                    threshold = finalThreshold,
                                    min = finalMin,
                                    max = if (tObj.has("max") && !tObj.isNull("max")) tObj.optDouble("max", Double.NaN).takeIf { !it.isNaN() && !it.isInfinite() } else null,
                                    discountPercent = tObj.optDouble("discountPercent", tObj.optDouble("discount_percent", 0.0)),
                                    freeQuantity = effectiveTierFreeQty,
                                    freeGifts = tierGifts,
                                    voucherAmount = tObj.optDouble("voucherAmount", tObj.optDouble("voucher_amount", 0.0)),
                                    unitPrice = if (tObj.has("unitPrice") && !tObj.isNull("unitPrice")) tObj.optDouble("unitPrice") else if (tObj.has("unit_price") && !tObj.isNull("unit_price")) tObj.optDouble("unit_price") else null
                                )
                            )
                        }
                    }

                    val rawTargetRefs = obj.optString("target_product_ref", "")
                    val parsedTargetRefs = if (rawTargetRefs.isNotBlank()) {
                        rawTargetRefs.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    } else emptyList()

                    val rawTargetFam = obj.optString("target_family", "")
                    val parsedTargetFams = if (rawTargetFam.isNotBlank()) {
                        rawTargetFam.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    } else emptyList()

                    val rawFreeRefs = obj.optString("free_product_ref", "")
                    val parsedFreeRefs = mutableListOf<String>()
                    val parsedFreeQuantities = mutableMapOf<String, Int>()

                    if (rawFreeRefs.isNotBlank()) {
                        rawFreeRefs.split(",").forEach { part ->
                            val trimmed = part.trim()
                            if (trimmed.isNotBlank() && parsedFreeRefs.size < 3) {
                                val pieces = trimmed.split(":").map { it.trim() }
                                val ref = pieces[0]
                                val qty = pieces.getOrNull(1)?.toIntOrNull() ?: obj.optInt("free_quantity", 1)
                                if (ref.isNotBlank()) {
                                    parsedFreeRefs.add(ref)
                                    parsedFreeQuantities[ref] = qty
                                }
                            }
                        }
                    }
                    val fpqObj = obj.optJSONObject("free_product_quantities")
                    if (fpqObj != null) {
                        val keys = fpqObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            parsedFreeQuantities[k] = fpqObj.optInt(k, 1)
                        }
                    }

                    val promoThreshold = if (obj.has("threshold") && !obj.isNull("threshold")) obj.optDouble("threshold", 1.0) else 1.0

                    list.add(
                        Promotion(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            description = obj.optString("description", ""),
                            type = pType,
                            targetType = tTargetType,
                            targetFamily = obj.optStringOrNull("target_family"),
                            targetFamilies = parsedTargetFams,
                            targetProductId = obj.optStringOrNull("target_product_id"),
                            targetProductRef = if (parsedTargetRefs.isNotEmpty()) parsedTargetRefs.first() else obj.optStringOrNull("target_product_ref"),
                            targetProductRefs = parsedTargetRefs,
                            targetProductName = obj.optStringOrNull("target_product_name"),
                            threshold = promoThreshold,
                            discountPercent = obj.optDouble("discount_percent", 0.0),
                            freeItemType = fFreeItemType,
                            freeProductId = obj.optStringOrNull("free_product_id"),
                            freeProductRef = if (parsedFreeRefs.isNotEmpty()) parsedFreeRefs.first() else obj.optStringOrNull("free_product_ref"),
                            freeProductRefs = parsedFreeRefs,
                            freeProductQuantities = parsedFreeQuantities,
                            freeProductName = obj.optStringOrNull("free_product_name"),
                            freeQuantity = obj.optInt("free_quantity", 0),
                            tiers = tiersList,
                            voucherAmount = obj.optDouble("voucher_amount", 0.0),
                            unitPrice = when {
                                obj.has("unit_price") && !obj.isNull("unit_price") -> obj.optDouble("unit_price")
                                obj.has("unitPrice") && !obj.isNull("unitPrice") -> obj.optDouble("unitPrice")
                                else -> tiersList.firstOrNull { (it.unitPrice ?: 0.0) > 0.0 }?.unitPrice
                            },
                            isActive = obj.optBoolean("is_active", true),
                            // PROMO-MOB-01 : une date vide (sans date de fin) ne doit jamais expirer la promotion (identique Web)
                            startDate = if (obj.isNull("start_date")) "" else obj.optString("start_date", ""),
                            endDate = if (obj.isNull("end_date")) "" else obj.optString("end_date", "")
                        )
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext if (list.isNotEmpty()) list else com.bardahl.maroc.util.PromotionEngine.defaultPromotions
    }

    // ─── MAC FILTERING & DEVICE SECURITY (Stored via Supabase logs table) ────────

    suspend fun fetchAuthorizedMacsForCommercial(commercialId: String): List<String> = withContext(Dispatchers.IO) {
        val list = mutableListOf<String>()
        try {
            val conn = getConnection("logs?entity=eq.commercial_device&select=*&limit=200")
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                for (i in 0 until jsonArray.length()) {
                    val row = jsonArray.getJSONObject(i)
                    val details = row.optJSONObject("details") ?: continue
                    val cId = details.optString("commercialId", row.optString("entity_id", ""))
                    val isActive = details.optBoolean("isActive", true)
                    val mac = details.optString("macAddress", "").trim().uppercase()
                    if (cId.equals(commercialId, ignoreCase = true) && isActive && mac.isNotBlank()) {
                        list.add(mac)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext list
    }

    suspend fun fetchMacFilteringConfig(): Pair<Boolean, Map<String, Boolean>> = withContext(Dispatchers.IO) {
        var isGlobalActive = true
        val statusMap = mutableMapOf<String, Boolean>()
        try {
            val conn = getConnection("logs?entity=eq.mac_filtering_config&select=*&limit=1&order=created_at.desc")
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                if (jsonArray.length() > 0) {
                    val row = jsonArray.getJSONObject(0)
                    val details = row.optJSONObject("details")
                    if (details != null) {
                        isGlobalActive = details.optBoolean("isGlobalFilteringActive", true)
                        val statusObj = details.optJSONObject("commercialsMacStatus")
                        if (statusObj != null) {
                            val keys = statusObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                statusMap[k] = statusObj.optBoolean(k, true)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext Pair(isGlobalActive, statusMap)
    }

    suspend fun postMacSecurityLog(
        commercialId: String,
        commercialName: String,
        commercialEmail: String,
        attemptedMac: String,
        deviceModel: String,
        status: String,
        reason: String,
        ipAddress: String = "Réseau Mobile / Wi-Fi"
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("logs", "POST")
            conn.doOutput = true
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())

            val details = JSONObject().apply {
                put("commercialId", commercialId)
                put("commercialName", commercialName)
                put("commercialEmail", commercialEmail)
                put("attemptedMac", attemptedMac.trim().uppercase())
                put("deviceModel", deviceModel)
                put("status", status.trim().uppercase())
                put("reason", reason)
                put("ipAddress", ipAddress)
                put("timestamp", nowIso)
            }

            val payload = JSONObject().apply {
                put("action", "MAC_ATTEMPT_${status.trim().uppercase()}")
                put("entity", "mac_security_log")
                if (commercialId.contains("-")) {
                    put("entity_id", commercialId)
                }
                put("details", details)
            }

            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
            val code = conn.responseCode
            return@withContext code in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    // ─── GLOBAL UNIQUE NUMBERING HELPERS (15-NEW-01) ─────────────────────────────

    suspend fun fetchGlobalOrderNumbers(): Set<String> = withContext(Dispatchers.IO) {
        val nums = mutableSetOf<String>()
        try {
            val conn = getConnection("orders?select=order_number&limit=1000")
            if (conn.responseCode == 200) {
                val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                for (i in 0 until arr.length()) {
                    val n = arr.optJSONObject(i)?.optString("order_number", "")?.trim().orEmpty()
                    if (n.isNotBlank()) nums.add(n)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext nums
    }

    suspend fun fetchGlobalDevisNumbers(): Set<String> = withContext(Dispatchers.IO) {
        val nums = mutableSetOf<String>()
        try {
            val conn = getConnection("logs?entity=eq.devis&select=details&order=created_at.desc&limit=1000")
            if (conn.responseCode == 200) {
                val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                for (i in 0 until arr.length()) {
                    val d = arr.optJSONObject(i)?.optJSONObject("details")
                    val n = d?.optString("devisNumber", "")?.trim().orEmpty()
                    if (n.isNotBlank()) nums.add(n)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext nums
    }

    // ─── DEVIS / ESTIMATIONS (Stored via Supabase logs table with entity = 'devis') ────

    suspend fun fetchDevis(): List<Devis> = withContext(Dispatchers.IO) {
        val list = mutableListOf<Devis>()
        val seenLogicalIds = mutableSetOf<String>()
        try {
            val conn = getConnection("logs?entity=eq.devis&select=*&order=created_at.desc&limit=1000")
            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonStr)
                for (i in 0 until jsonArray.length()) {
                    val row = jsonArray.getJSONObject(i)
                    val details = row.optJSONObject("details") ?: continue
                    val logicalId = details.optString("id", "").ifBlank { row.getString("id") }
                    if (!seenLogicalIds.add(logicalId)) continue

                    // Parse items
                    val itemsList = mutableListOf<OrderItem>()
                    val itemsArr = details.optJSONArray("items")
                    if (itemsArr != null) {
                        for (j in 0 until itemsArr.length()) {
                            val itObj = itemsArr.getJSONObject(j)
                            itemsList.add(
                                OrderItem(
                                    id = itObj.optString("id", java.util.UUID.randomUUID().toString()),
                                    orderId = itObj.optString("orderId", ""),
                                    productId = itObj.optString("productId", ""),
                                    productName = itObj.optString("productName", itObj.optString("name", "")),
                                    productReference = itObj.optString("productReference", itObj.optString("reference", "")),
                                    quantity = itObj.optInt("quantity", itObj.optInt("qty", 1)),
                                    freeQuantity = itObj.optInt("freeQuantity", itObj.optInt("qtyGratuit", 0)),
                                    unitPriceTtc = itObj.optDouble("unitPriceTtc", itObj.optDouble("priceTtc", 0.0)),
                                    discountPercentage = itObj.optDouble("discountPercentage", itObj.optDouble("remise", itObj.optDouble("remisePercent", 0.0))),
                                    promoTag = itObj.optString("promoTag", ""),
                                    tvaRate = itObj.optDouble("tvaRate", 20.0),
                                    unitsPerBox = itObj.optInt("unitsPerBox", itObj.optInt("unitsPerCarton", 12)),
                                    isPriceModified = itObj.optBoolean("isPriceModified", false)
                                )
                            )
                        }
                    }

                    val rawStatus = details.optString("status", "EN_ATTENTE").uppercase()
                    val st = when (rawStatus) {
                        "VALIDE", "VALIDATED" -> DevisStatus.VALIDE
                        "CONVERTI", "CONVERTED" -> DevisStatus.CONVERTI
                        "EXPIRE", "EXPIRED" -> DevisStatus.EXPIRE
                        else -> DevisStatus.EN_ATTENTE
                    }

                    list.add(
                        Devis(
                            id = details.optString("id", row.getString("id")),
                            devisNumber = details.optString("devisNumber", "DEV-2026-0001"),
                            commercialId = details.optString("commercialId", details.optString("commercialDbId", row.optString("entity_id", ""))),
                            commercialName = details.optString("commercialName", ""),
                            commercialEmail = details.optString("commercialEmail", ""),
                            clientId = details.optString("clientId", details.optString("clientDbId", "")),
                            clientName = details.optString("clientName", ""),
                            clientIce = details.optString("clientIce", ""),
                            clientCity = details.optString("clientCity", ""),
                            clientAddress = details.optString("clientAddress", ""),
                            clientPhone = details.optString("clientPhone", ""),
                            date = details.optString("date", row.optString("created_at", "").take(10)),
                            validityDate = details.optString("validityDate", ""),
                            status = st,
                            items = itemsList,
                            paymentMethod = details.optString("paymentMethod", "Chèque"),
                            modeExpedition = details.optString("modeExpedition", "Transport Bardahl"),
                            remarque = details.optString("remarque", ""),
                            promoNote = details.optString("promoNote", "").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
                            selectedPromoId = details.optString("selectedPromoId", "AUTO").ifBlank { "AUTO" },
                            remisePercent = details.optDouble("remisePercent", 0.0),
                            remiseMontant = details.optDouble("remiseMontant", 0.0),
                            voucherDiscount = details.optDouble("voucherDiscount", 0.0),
                            totalFreeItems = details.optInt("totalFreeItems", itemsList.sumOf { it.freeQuantity }),
                            totalHt = details.optDouble("totalHt", 0.0),
                            totalDiscount = details.optDouble("totalDiscount", 0.0),
                            totalTva = details.optDouble("totalTva", 0.0),
                            totalTtc = details.optDouble("totalTtc", 0.0),
                            convertedOrderNumber = details.optString("convertedOrderNumber", null).takeIf { !it.isNullOrBlank() },
                            convertedOrderId = details.optString("convertedOrderId", null).takeIf { !it.isNullOrBlank() },
                            convertedAt = details.optString("convertedAt", null).takeIf { !it.isNullOrBlank() }
                        )
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return@withContext list
    }

    private fun buildDevisDetailsJson(devis: Devis, createdAtIso: String? = null): JSONObject {
        val itemsArr = JSONArray()
        devis.items.forEach { itm ->
            itemsArr.put(
                JSONObject().apply {
                    put("id", itm.id)
                    put("productId", itm.productId)
                    put("productName", itm.productName)
                    put("productReference", itm.productReference)
                    put("reference", itm.productReference)
                    put("quantity", itm.quantity)
                    put("qty", itm.quantity)
                    put("freeQuantity", itm.freeQuantity)
                    put("qtyGratuit", itm.freeQuantity)
                    put("unitPriceTtc", itm.unitPriceTtc)
                    put("priceTtc", itm.unitPriceTtc)
                    put("discountPercentage", itm.discountPercentage)
                    put("remise", itm.discountPercentage)
                    put("remisePercent", if (itm.discountPercentage > 0.0) itm.discountPercentage.toString() else "")
                    put("promoTag", itm.promoTag)
                    put("tvaRate", itm.tvaRate)
                    put("unitsPerBox", itm.unitsPerBox)
                    put("unitsPerCarton", itm.unitsPerBox)
                    put("isPriceModified", itm.isPriceModified)
                }
            )
        }

        return JSONObject().apply {
            put("id", devis.id)
            put("devisNumber", devis.devisNumber)
            put("commercialId", devis.commercialId)
            put("commercialDbId", devis.commercialId)
            put("commercialName", devis.commercialName)
            put("commercialEmail", devis.commercialEmail)
            put("clientId", devis.clientId)
            put("clientDbId", devis.clientId)
            put("clientName", devis.clientName)
            put("clientIce", devis.clientIce)
            put("clientCity", devis.clientCity)
            put("clientAddress", devis.clientAddress)
            put("clientPhone", devis.clientPhone)
            put("date", devis.date)
            put("validityDate", devis.validityDate)
            put("status", devis.status.name)
            put("items", itemsArr)
            put("paymentMethod", devis.paymentMethod)
            put("modeExpedition", devis.modeExpedition)
            put("remarque", devis.remarque)
            if (!devis.promoNote.isNullOrBlank()) put("promoNote", devis.promoNote)
            put("selectedPromoId", devis.selectedPromoId)
            put("remisePercent", devis.remisePercent)
            put("remiseMontant", devis.remiseMontant)
            put("voucherDiscount", devis.voucherDiscount)
            put("totalFreeItems", devis.totalFreeItems)
            put("totalHt", devis.totalHt)
            put("totalDiscount", devis.totalDiscount)
            put("totalTva", devis.totalTva)
            put("totalTtc", devis.totalTtc)
            put("convertedOrderNumber", devis.convertedOrderNumber)
            put("convertedOrderId", devis.convertedOrderId)
            put("convertedAt", devis.convertedAt)
            if (!createdAtIso.isNullOrBlank()) put("createdAt", createdAtIso)
        }
    }

    suspend fun postDevis(devis: Devis): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = getConnection("logs", "POST")
            conn.doOutput = true
            val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())

            val payload = JSONObject().apply {
                put("action", "DEVIS_" + devis.status.name)
                put("entity", "devis")
                if (devis.commercialId.contains("-")) {
                    put("entity_id", devis.commercialId)
                }
                put("details", buildDevisDetailsJson(devis, nowIso))
            }

            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
            val code = conn.responseCode
            return@withContext code in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun updateDevis(devis: Devis): Boolean = withContext(Dispatchers.IO) {
        try {
            val getConn = getConnection("logs?entity=eq.devis&select=id,details&order=created_at.desc&limit=1000")
            val matchingRowIds = mutableListOf<String>()
            if (getConn.responseCode == 200) {
                val str = getConn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(str)
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val rowId = r.optString("id", "")
                    val d = r.optJSONObject("details")
                    val dId = d?.optString("id", "") ?: ""
                    if (rowId.isNotBlank() && (dId == devis.id || rowId == devis.id)) {
                        matchingRowIds.add(rowId)
                    }
                }
            }

            if (matchingRowIds.isNotEmpty()) {
                val targetRowId = matchingRowIds.first()
                val patchConn = getConnection("logs?id=eq.$targetRowId", "PATCH")
                patchConn.doOutput = true

                val payload = JSONObject().apply {
                    put("action", "DEVIS_" + devis.status.name)
                    put("details", buildDevisDetailsJson(devis))
                }

                patchConn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
                val patchOk = patchConn.responseCode in 200..299

                // Supprimer d'éventuelles lignes fantômes plus anciennes ayant exactement le même details.id
                if (patchOk && matchingRowIds.size > 1) {
                    for (dupRowId in matchingRowIds.drop(1)) {
                        try {
                            val delConn = getConnection("logs?id=eq.$dupRowId", "DELETE")
                            delConn.responseCode
                        } catch (_: Exception) {}
                    }
                }
                return@withContext patchOk
            } else {
                return@withContext postDevis(devis)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }

    suspend fun deleteDevis(devisId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val getConn = getConnection("logs?entity=eq.devis&select=id,details&order=created_at.desc&limit=1000")
            val targetRowIds = mutableListOf<String>()
            if (getConn.responseCode == 200) {
                val str = getConn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(str)
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val rowId = r.optString("id", "")
                    val d = r.optJSONObject("details")
                    if (rowId == devisId || (d != null && d.optString("id", "") == devisId)) {
                        if (rowId.isNotBlank()) targetRowIds.add(rowId)
                    }
                }
            }

            if (targetRowIds.isNotEmpty()) {
                var allOk = true
                for (rowId in targetRowIds) {
                    val delConn = getConnection("logs?id=eq.$rowId", "DELETE")
                    if (delConn.responseCode !in 200..299) allOk = false
                }
                return@withContext allOk
            }
            return@withContext false
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext false
        }
    }
}

/** Lecture d'une chaîne JSON en traitant JSON null / "null" / vide comme absent (évite la valeur "null" d'Android). */
internal fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val v = optString(key, "").trim()
    return if (v.isEmpty() || v.equals("null", ignoreCase = true)) null else v
}
