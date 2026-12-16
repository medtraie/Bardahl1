package com.bardahl.maroc.data.repository

import com.bardahl.maroc.data.local.*
import com.bardahl.maroc.data.remote.SupabaseService
import com.bardahl.maroc.domain.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ClientRepository(
    private val clientDao: ClientDao,
    private val supabaseService: SupabaseService
) {
    fun getClients(commercialId: String?): Flow<List<Client>> {
        val flow = if (commercialId != null) {
            clientDao.getClientsByCommercial(commercialId)
        } else {
            clientDao.getAllClients()
        }
        return flow.map { entities ->
            entities.map { e ->
                Client(
                    id = e.id,
                    commercialId = e.commercialId,
                    companyName = e.companyName,
                    ice = e.ice,
                    rc = e.rc,
                    ifCode = e.ifCode,
                    patente = e.patente,
                    address = e.address,
                    city = e.city,
                    phone = e.phone,
                    email = e.email,
                    clientType = try { ClientType.valueOf(e.clientType) } catch (ex: Exception) { ClientType.GARAGE }
                )
            }
        }
    }

    suspend fun saveClient(client: Client) {
        val entity = ClientEntity(
            id = client.id,
            commercialId = client.commercialId,
            companyName = client.companyName,
            ice = client.ice,
            rc = client.rc,
            ifCode = client.ifCode,
            patente = client.patente,
            address = client.address,
            city = client.city,
            phone = client.phone,
            email = client.email,
            clientType = client.clientType.name,
            isSynced = false
        )
        clientDao.insertClient(entity)
        supabaseService.postClient(client)
    }

    suspend fun updateClient(client: Client) {
        val entity = ClientEntity(
            id = client.id,
            commercialId = client.commercialId,
            companyName = client.companyName,
            ice = client.ice,
            rc = client.rc,
            ifCode = client.ifCode,
            patente = client.patente,
            address = client.address,
            city = client.city,
            phone = client.phone,
            email = client.email,
            clientType = client.clientType.name,
            isSynced = false
        )
        clientDao.insertClient(entity)
        supabaseService.updateClient(client)
    }

    suspend fun deleteClient(id: String) {
        clientDao.deleteClient(id)
        supabaseService.deleteClient(id)
    }

    suspend fun fetchRemoteClientsDirectly(commercialId: String? = null): List<Client> {
        val remote = supabaseService.fetchClients(commercialId)
        if (remote.isNotEmpty()) {
            val entities = remote.map { c ->
                ClientEntity(
                    id = c.id,
                    commercialId = c.commercialId,
                    companyName = c.companyName,
                    ice = c.ice,
                    rc = c.rc,
                    ifCode = c.ifCode,
                    patente = c.patente,
                    address = c.address,
                    city = c.city,
                    phone = c.phone,
                    email = c.email,
                    clientType = c.clientType.name,
                    isSynced = true
                )
            }
            try {
                entities.chunked(100).forEach { batch ->
                    clientDao.insertClients(batch)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
        return remote
    }
}

class ProductRepository(
    private val productDao: ProductDao,
    private val supabaseService: SupabaseService
) {
    private fun Product.toEntity() = ProductEntity(
        id = id,
        categoryId = categoryId,
        code = code,
        reference = reference,
        name = name,
        description = description,
        viscosity = viscosity,
        volume = volume,
        packaging = packaging,
        unitsPerBox = unitsPerBox,
        unitPriceTtc = unitPriceTtc,
        stockQuantity = stockQuantity,
        imageUrl = imageUrl
    )

    fun getProducts(): Flow<List<Product>> {
        return productDao.getAllProducts().map { entities ->
            entities.map { e ->
                Product(
                    id = e.id,
                    categoryId = e.categoryId,
                    code = e.code,
                    reference = e.reference,
                    name = e.name,
                    description = e.description,
                    viscosity = e.viscosity,
                    volume = e.volume,
                    packaging = e.packaging,
                    unitPriceTtc = e.unitPriceTtc,
                    stockQuantity = e.stockQuantity,
                    imageUrl = e.imageUrl,
                    explicitUnitsPerBox = e.unitsPerBox
                )
            }
        }
    }

    suspend fun saveProduct(product: Product) {
        try { productDao.insertProduct(product.toEntity()) } catch (_: Throwable) {}
        supabaseService.postProduct(product)
    }

    suspend fun updateProduct(product: Product) {
        try { productDao.insertProduct(product.toEntity()) } catch (_: Throwable) {}
        supabaseService.updateProduct(product)
    }

    suspend fun deleteProduct(product: Product) {
        try { productDao.deleteProduct(product.id) } catch (_: Throwable) {}
        supabaseService.deleteProduct(product)
    }

    suspend fun fetchRemoteProductsDirectly(): List<Product> {
        val remote = supabaseService.fetchProducts()
        if (remote.isNotEmpty()) {
            val entities = remote.map { it.toEntity() }
            try {
                entities.chunked(50).forEach { batch ->
                    productDao.insertProducts(batch)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
        return remote
    }
}

class OrderRepository(
    private val orderDao: OrderDao,
    private val syncQueueDao: SyncQueueDao,
    private val supabaseService: SupabaseService
) {
    fun getOrders(commercialId: String? = null): Flow<List<Order>> {
        val flow = if (commercialId != null) {
            orderDao.getOrdersByCommercial(commercialId)
        } else {
            orderDao.getAllOrders()
        }
        return flow.map { entities ->
            entities.map { e ->
                var selectedPromo = "AUTO"
                var city = ""
                var ice = ""
                var payment = "Chèque"
                var expedition = "Transport Bardahl"
                var remarque = ""
                var promoNote = ""
                var remPct = 0.0
                var remMnt = 0.0
                var voucher = 0.0
                val obs = e.observations?.trim().orEmpty()
                if (obs.startsWith("{") && obs.endsWith("}")) {
                    try {
                        val j = org.json.JSONObject(obs)
                        selectedPromo = j.optString("selectedPromoId", "AUTO").ifBlank { "AUTO" }
                        city = j.optString("clientCity", "")
                        ice = j.optString("clientIce", "")
                        payment = j.optString("paymentMethod", "Chèque")
                        expedition = j.optString("modeExpedition", "Transport Bardahl")
                        remarque = j.optString("remarque", "")
                        promoNote = j.optString("promoNote", "")
                        remPct = j.optDouble("remisePercent", 0.0)
                        remMnt = j.optDouble("remiseMontant", 0.0)
                        voucher = j.optDouble("voucherDiscount", 0.0)
                    } catch (_: Exception) {}
                }
                Order(
                    id = e.id,
                    orderNumber = e.orderNumber,
                    commercialId = e.commercialId,
                    commercialName = e.commercialName,
                    clientId = e.clientId,
                    clientName = e.clientName,
                    clientCity = city,
                    clientIce = ice,
                    orderDate = e.orderDate,
                    status = try { OrderStatus.valueOf(e.status) } catch (ex: Exception) { OrderStatus.DRAFT },
                    paymentMethod = payment,
                    modeExpedition = expedition,
                    remarque = remarque,
                    promoNote = promoNote,
                    selectedPromoId = selectedPromo,
                    remisePercent = remPct,
                    remiseMontant = remMnt,
                    voucherDiscount = voucher,
                    totalHt = e.totalHt,
                    totalDiscount = e.totalDiscount,
                    totalTva = e.totalTva,
                    totalTtc = e.totalTtc,
                    observations = e.observations,
                    isSynced = e.isSynced
                )
            }
        }
    }

    suspend fun fetchRemoteOrdersDirectly(): List<Order> {
        val remote = supabaseService.fetchOrders()
        if (remote.isNotEmpty()) {
            val entities = remote.map { o ->
                OrderEntity(
                    id = o.id,
                    orderNumber = o.orderNumber,
                    commercialId = o.commercialId,
                    commercialName = o.commercialName,
                    clientId = o.clientId,
                    clientName = o.clientName,
                    orderDate = o.orderDate,
                    status = o.status.name,
                    totalHt = o.totalHt,
                    totalDiscount = o.totalDiscount,
                    totalTva = o.totalTva,
                    totalTtc = o.totalTtc,
                    observations = o.observations,
                    isSynced = true
                )
            }
            try {
                entities.chunked(50).forEach { batch ->
                    orderDao.insertOrders(batch)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
        return remote
    }

    suspend fun saveOrder(order: Order) {
        val entity = OrderEntity(
            id = order.id,
            orderNumber = order.orderNumber,
            commercialId = order.commercialId,
            commercialName = order.commercialName,
            clientId = order.clientId,
            clientName = order.clientName,
            orderDate = order.orderDate,
            status = order.status.name,
            totalHt = order.totalHt,
            totalDiscount = order.totalDiscount,
            totalTva = order.totalTva,
            totalTtc = order.totalTtc,
            observations = order.observations,
            isSynced = false
        )
        val items = order.items.map { i ->
            OrderItemEntity(
                id = i.id,
                orderId = order.id,
                productId = i.productId,
                productName = i.productName,
                productReference = i.productReference,
                quantity = i.quantity,
                unitPriceTtc = i.unitPriceTtc,
                discountPercentage = i.discountPercentage,
                tvaRate = i.tvaRate
            )
        }
        orderDao.insertOrder(entity)
        orderDao.insertOrderItems(items)

        // Try syncing online
        val success = supabaseService.postOrder(order)
        if (success) {
            orderDao.updateOrderStatus(order.id, order.status.name, true)
        } else {
            syncQueueDao.enqueue(
                SyncQueueItem(
                    entityType = "ORDER",
                    entityId = order.id,
                    action = "INSERT",
                    payloadJson = order.id
                )
            )
        }
    }

    suspend fun updateOrder(order: Order) {
        val entity = OrderEntity(
            id = order.id,
            orderNumber = order.orderNumber,
            commercialId = order.commercialId,
            commercialName = order.commercialName,
            clientId = order.clientId,
            clientName = order.clientName,
            orderDate = order.orderDate,
            status = order.status.name,
            totalHt = order.totalHt,
            totalDiscount = order.totalDiscount,
            totalTva = order.totalTva,
            totalTtc = order.totalTtc,
            observations = order.observations,
            isSynced = false
        )
        val items = order.items.map { i ->
            OrderItemEntity(
                id = i.id,
                orderId = order.id,
                productId = i.productId,
                productName = i.productName,
                productReference = i.productReference,
                quantity = i.quantity,
                unitPriceTtc = i.unitPriceTtc,
                discountPercentage = i.discountPercentage,
                tvaRate = i.tvaRate
            )
        }
        orderDao.insertOrder(entity)
        orderDao.deleteOrderItems(order.id)
        orderDao.insertOrderItems(items)

        val success = supabaseService.updateOrder(order)
        if (success) {
            orderDao.updateOrderStatus(order.id, order.status.name, true)
        }
    }
}
