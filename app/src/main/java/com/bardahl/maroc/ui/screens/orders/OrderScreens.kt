package com.bardahl.maroc.ui.screens.orders

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import com.bardahl.maroc.domain.model.CompanyInfo
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bardahl.maroc.domain.model.*
import com.bardahl.maroc.ui.components.*
import com.bardahl.maroc.ui.theme.*
import com.bardahl.maroc.ui.viewmodels.*
import com.bardahl.maroc.util.ExcelExporter
import com.bardahl.maroc.util.PdfGenerator
import com.bardahl.maroc.util.PromotionEngine

@Composable
fun OrderListScreen(
    orderViewModel: OrderViewModel,
    authViewModel: AuthViewModel,
    onCreateOrderClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val orders by orderViewModel.orders.collectAsState()
    val authState by authViewModel.authState.collectAsState()
    val isRefreshing by orderViewModel.isRefreshing.collectAsState()
    val successState = authState as? AuthState.Success
    val currentUser = successState?.user
    val currentComm = successState?.commercial
    val isAdmin = currentUser?.role == UserRole.ADMIN
    val context = LocalContext.current

    // Refresh orders every time the screen is opened
    LaunchedEffect(Unit) {
        orderViewModel.refreshOrdersFromSupabase()
    }

    // Role-based order filtering - mirrors Web AppContext visibleOrders logic
    val userCommId = currentComm?.id ?: currentUser?.id ?: ""
    val userCommName = currentComm?.name ?: currentUser?.firstName ?: ""
    val userEmail = currentComm?.email ?: currentUser?.email ?: ""
    val userMatricule = currentComm?.matricule ?: ""

    val visibleOrders = if (isAdmin) {
        orders
    } else {
        orders.filter { o ->
            try {
                // 1. Direct commercialId match
                (userCommId.isNotBlank() && o.commercialId.equals(userCommId, ignoreCase = true)) ||
                // 2. Commercial Name match (exact, contains, e.g. "BAH", "BAM", "AMIA")
                (userCommName.isNotBlank() && (
                    o.commercialName.equals(userCommName, ignoreCase = true) ||
                    o.commercialName.contains(userCommName, ignoreCase = true) ||
                    userCommName.contains(o.commercialName, ignoreCase = true)
                )) ||
                // 3. Commercial Email match in observations or commercialName
                (userEmail.isNotBlank() && (
                    o.observations?.contains(userEmail, ignoreCase = true) == true ||
                    o.commercialName.contains(userEmail, ignoreCase = true) ||
                    (userEmail.contains("@") && o.observations?.contains(userEmail.substringBefore("@"), ignoreCase = true) == true)
                )) ||
                // 4. Commercial Matricule match (e.g. REP0007)
                (userMatricule.isNotBlank() && o.observations?.contains(userMatricule, ignoreCase = true) == true)
            } catch (_: Throwable) {
                false
            }
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedStatusFilter by remember { mutableStateOf("TOUS") }
    val statusFilters = listOf("TOUS", "EN ATTENTE", "VALIDÉ", "ENVOYÉ", "LIVRÉ", "ANNULÉ")
    var selectedOrderForDetails by remember { mutableStateOf<Order?>(null) }

    val filteredOrders = visibleOrders.filter { o ->
        val q = searchQuery.trim().lowercase()
        val matchesSearch = q.isBlank() ||
            o.orderNumber.lowercase().contains(q) ||
            o.clientName.lowercase().contains(q) ||
            o.commercialName.lowercase().contains(q) ||
            o.orderDate.lowercase().contains(q) ||
            o.paymentMethod.lowercase().contains(q) ||
            o.modeExpedition.lowercase().contains(q) ||
            String.format("%.2f", o.totalTtc).contains(q)

        val matchesStatus = when (selectedStatusFilter) {
            "TOUS" -> true
            "EN ATTENTE", "BROUILLON" -> o.status == OrderStatus.DRAFT
            "VALIDÉ" -> o.status == OrderStatus.VALIDATED
            "ENVOYÉ" -> o.status == OrderStatus.SENT
            "LIVRÉ" -> o.status == OrderStatus.DELIVERED
            "ANNULÉ" -> o.status == OrderStatus.CANCELLED
            else -> true
        }

        matchesSearch && matchesStatus
    }

    Scaffold(
        topBar = {
            BardahlHeader(
                title = "Bons de Commande",
                subtitle = "Historique & Duplicatas",
                onSettingsClick = onSettingsClick,
                actions = {
                    // Bouton Actualiser (Refresh)
                    IconButton(
                        onClick = {
                            orderViewModel.refreshOrdersFromSupabase {
                                Toast.makeText(context, "Données actualisées avec succès", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = BardahlYellow,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Actualiser les données",
                                tint = BardahlYellow
                            )
                        }
                    }

                    IconButton(onClick = {
                        val file = ExcelExporter.exportOrdersToCsv(context, orders)
                        Toast.makeText(context, "Export Excel généré : ${file.name}", Toast.LENGTH_LONG).show()
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Exporter Excel", tint = BardahlYellow)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateOrderClick,
                containerColor = BardahlYellow,
                contentColor = BardahlBlack,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nouveau Bon")
            }
        },
        containerColor = DarkBackground
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Search Bar
            BardahlTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "Rechercher par N° Bon, Client, Commercial...",
                leadingIcon = Icons.Default.Search
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Quick Sync Info & Actualiser Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${visibleOrders.size} bon(s) de commande",
                    fontSize = 11.sp,
                    color = TextSecondaryDark,
                    fontWeight = FontWeight.Medium
                )
                TextButton(
                    onClick = {
                        orderViewModel.refreshOrdersFromSupabase {
                            Toast.makeText(context, "Données actualisées avec succès", Toast.LENGTH_SHORT).show()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = null,
                        tint = BardahlYellow,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isRefreshing) "Actualisation..." else "Actualiser",
                        fontSize = 11.sp,
                        color = BardahlYellow,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Status Filter Chips Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                statusFilters.forEach { status ->
                    val isSelected = selectedStatusFilter == status
                    val count = when (status) {
                        "TOUS" -> visibleOrders.size
                        "EN ATTENTE" -> visibleOrders.count { it.status == OrderStatus.DRAFT }
                        "VALIDÉ" -> visibleOrders.count { it.status == OrderStatus.VALIDATED }
                        "ENVOYÉ" -> visibleOrders.count { it.status == OrderStatus.SENT }
                        "LIVRÉ" -> visibleOrders.count { it.status == OrderStatus.DELIVERED }
                        "ANNULÉ" -> visibleOrders.count { it.status == OrderStatus.CANCELLED }
                        else -> 0
                    }

                    val chipBg = if (isSelected) BardahlYellow else DarkSurface
                    val chipTextColor = if (isSelected) BardahlBlack else TextSecondaryDark
                    val chipBorder = if (isSelected) BardahlYellow else BardahlCardBorder

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(chipBg)
                            .border(1.dp, chipBorder, RoundedCornerShape(20.dp))
                            .clickable { selectedStatusFilter = status }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = status,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                            color = chipTextColor
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) BardahlBlack.copy(alpha = 0.15f) else DarkBackground)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$count",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) BardahlBlack else BardahlYellow
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (filteredOrders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank() || selectedStatusFilter != "TOUS")
                            "Aucun bon de commande ne correspond aux filtres de recherche."
                        else
                            "Aucun bon de commande trouvé.\nUtilisez le bouton + ci-dessous pour en créer un.",
                        color = TextSecondaryDark,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(filteredOrders, key = { idx, o -> "${o.id}_$idx" }) { _, order ->
                        OrderCardDetailed(
                            order = order,
                            onPdfClick = {
                                PdfGenerator.generateOrderPdf(context, order)
                                Toast.makeText(context, "Téléchargement Bon de Commande PDF en cours...", Toast.LENGTH_SHORT).show()
                            },
                            onEditClick = {
                                orderViewModel.setEditingOrder(order)
                                onCreateOrderClick()
                            }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(80.dp)) }
                }
            }
        }
    }
}

@Composable
fun OrderCardDetailed(
    order: Order,
    onPdfClick: () -> Unit,
    onEditClick: (() -> Unit)? = null
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(order.orderNumber, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimaryDark)
                    Text(order.orderDate, fontSize = 11.sp, color = TextSecondaryDark)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isAnormal = order.hasAnormalPrice || order.items.any { it.isPriceModified }
                    if (isAnormal) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x33FF453A))
                                .border(1.dp, Color(0xFFFF453A), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("⚠️ Anormal", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF453A))
                        }
                    }
                    StatusBadge(order.status)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BardahlCardBorder)
            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Client : ${order.clientName}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimaryDark)
                if (order.totalFreeItems > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StatusDelivered.copy(alpha = 0.2f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("+${order.totalFreeItems} Offert(s)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Commercial : ", fontSize = 12.sp, color = TextSecondaryDark)
                val isAdminOrder = order.commercialId == "e7fa1dfe-4bfc-49fb-82a6-142e4724942c" ||
                        order.commercialName.contains("Admin", ignoreCase = true) ||
                        order.commercialName.contains("Direction", ignoreCase = true)
                if (isAdminOrder) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(BardahlYellow.copy(alpha = 0.15f))
                            .border(1.dp, BardahlYellow.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("🛡️ Créé par Administrateur", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    }
                } else {
                    Text(order.commercialName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimaryDark)
                }
            }
            Text("Mode de Paiement : ${order.paymentMethod}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)

            if (!order.promoNote.isNullOrBlank()) {
                Text("Promo : ${order.promoNote}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
            }

            if (order.totalDiscount > 0) {
                Text("Remise Commerciale : -${String.format("%.2f DH", order.totalDiscount)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = StatusCancelled)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("Total HT: ${String.format("%.2f DH", order.totalHt)}", fontSize = 11.sp, color = TextSecondaryDark)
                    Text("TOTAL TTC: ${String.format("%.2f DH", order.totalTtc)}", fontSize = 16.sp, fontWeight = FontWeight.Black, color = BardahlYellow)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onEditClick != null) {
                        IconButton(
                            onClick = onEditClick,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(BardahlYellow.copy(alpha = 0.15f))
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Modifier Commande", tint = BardahlYellow)
                        }
                    }
                    IconButton(
                        onClick = onPdfClick,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(BardahlYellow.copy(alpha = 0.15f))
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Télécharger PDF", tint = BardahlYellow)
                    }
                }
            }
        }
    }
}

@Composable
fun OrderCreateScreen(
    orderViewModel: OrderViewModel,
    clientViewModel: ClientViewModel,
    productViewModel: ProductViewModel,
    authViewModel: AuthViewModel,
    onOrderCreated: () -> Unit
) {
    val clients by clientViewModel.clientsList.collectAsState()
    val products by productViewModel.products.collectAsState()
    val existingOrders by orderViewModel.orders.collectAsState()
    val promotions by orderViewModel.promotions.collectAsState()
    val authState by authViewModel.authState.collectAsState()
    val currentUser = (authState as? AuthState.Success)?.user
    val context = LocalContext.current

    // Commercial identity from logged-in user
    val commercialId = currentUser?.id ?: ""
    val commercialName = currentUser?.firstName ?: ""
    val isAdmin = currentUser?.role == UserRole.ADMIN

    // Role-based client filtering - only show clients assigned to this commercial (or all for admin)
    val visibleClients = remember(clients, isAdmin, commercialId) {
        if (isAdmin) {
            clients
        } else {
            clients.filter { it.commercialId == commercialId }
        }
    }

    val orderToEdit by orderViewModel.editingOrder.collectAsState()
    val isEditMode = orderToEdit != null

    LaunchedEffect(Unit) {
        clientViewModel.refreshClientsFromSupabase()
        orderViewModel.refreshOrdersFromSupabase()
        productViewModel.refreshProductsFromSupabase()
        orderViewModel.refreshPromotions()
    }

    // Suggested Next Serial Number
    val suggestedOrderNumber = remember(existingOrders) {
        com.bardahl.maroc.util.NumberGenerator.getNextOrderNumber(existingOrders)
    }

    var customOrderNumber by remember { mutableStateOf("") }
    var selectedPaymentMethod by remember { mutableStateOf("Chèque") }
    var selectedModeExpedition by remember { mutableStateOf("Transport Bardahl") }
    var remarqueInput by remember { mutableStateOf("") }
    var selectedPromoId by remember { mutableStateOf("AUTO") }

    var selectedClient by remember { mutableStateOf<Client?>(null) }
    var selectedItems by remember { mutableStateOf(listOf<OrderItem>()) }

    var globalRemisePercentStr by remember { mutableStateOf("0") }
    var globalRemiseMontantStr by remember { mutableStateOf("") }

    var showProductBrowser by remember { mutableStateOf(false) }
    var productToQuantityPick by remember { mutableStateOf<Product?>(null) }

    // Client search state
    var clientSearch by remember { mutableStateOf("") }
    var commercialPromoChoices by remember { mutableStateOf(mapOf<String, String>()) }

    // PRIX-01: Price edit state
    var itemIndexToEditPrice by remember { mutableStateOf<Int?>(null) }
    var itemIndexToEditRemise by remember { mutableStateOf<Int?>(null) }
    var tempPriceInput by remember { mutableStateOf("") }
    var itemToEditIndex by remember { mutableStateOf<Int?>(null) }
    var editCartonsInput by remember { mutableStateOf("") }
    var editUnitsInput by remember { mutableStateOf("") }
    // PROMO-ALL-02: Sélecteur manuel de produit filtré par famille
    var familyPromoSelectedProduct by remember { mutableStateOf<Product?>(null) }
    var familyPromoDropdownExpanded by remember { mutableStateOf(false) }
    var familyPromoCartonsInput by remember { mutableStateOf("1") }

    // Pre-fill state when editing an order
    LaunchedEffect(orderToEdit, clients, products) {
        val o = orderToEdit
        if (o != null) {
            customOrderNumber = o.orderNumber
            selectedPaymentMethod = o.paymentMethod
            selectedModeExpedition = o.modeExpedition
            remarqueInput = o.remarque
            selectedPromoId = o.selectedPromoId.ifBlank { "AUTO" }
            selectedClient = clients.find { it.id == o.clientId || it.companyName.equals(o.clientName, ignoreCase = true) }
            if (o.remisePercent > 0.0) {
                globalRemisePercentStr = o.remisePercent.toString()
            }
            if (o.remiseMontant > 0.0) {
                globalRemiseMontantStr = o.remiseMontant.toString()
            }

            // CMD-01 & CMD-02: Separate distinct gifts unless mode NONE (preserve manual gifts)
            val distinctGiftLines = if (o.selectedPromoId == "NONE") emptyList() else o.items.filter {
                (it.quantity == 0 || it.unitPriceTtc == 0.0) &&
                (it.freeQuantity > 0 || it.promoTag.contains("Offert", ignoreCase = true) || it.promoTag.contains("Cadeau", ignoreCase = true))
            }
            val purchasedLines = o.items.filter { !distinctGiftLines.contains(it) }

            selectedItems = purchasedLines.map { item ->
                val meta = products.find { it.id == item.productId || it.reference == item.productReference }
                val upb = meta?.unitsPerBox ?: (if (item.unitsPerBox > 0) item.unitsPerBox else 12)
                val isModified = item.isPriceModified
                val baseUnitPrice = if (!isModified && meta != null && meta.unitPriceTtc > 0.0) meta.unitPriceTtc else item.unitPriceTtc
                item.copy(
                    unitPriceTtc = baseUnitPrice,
                    unitsPerBox = upb,
                    initialQuantity = item.quantity,
                    initialFreeQuantity = item.freeQuantity,
                    isPriceModified = isModified
                )
            }
        }
    }

    // Real-time Automatic Promotions Engine (Sections 1-16)
    val promoAnalysis = remember(selectedItems, products, promotions, commercialPromoChoices, selectedPromoId) {
        PromotionEngine.evaluatePromotions(
            items = selectedItems,
            allProducts = products,
            promotions = promotions,
            selectedChoices = commercialPromoChoices,
            selectedPromoId = selectedPromoId
        )
    }

    // Global Financial Calculations (Free units are 0 DH + Tarif dégressif Type 5)
    val grossTotalTtc = selectedItems.mapIndexed { idx, item ->
        val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
        val effectiveUnitPrice = if (promoUnitPrice != null && !item.isPriceModified) promoUnitPrice else item.unitPriceTtc
        effectiveUnitPrice * item.quantity
    }.sum()
    val manualLineDiscountAmount = selectedItems.mapIndexed { idx, item ->
        val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
        val effectiveUnitPrice = if (promoUnitPrice != null && !item.isPriceModified) promoUnitPrice else item.unitPriceTtc
        if (item.discountPercentage > 0.0) (effectiveUnitPrice * item.quantity) * (item.discountPercentage / 100.0) else 0.0
    }.sum()
    val autoLinePromoDiscountAmount = selectedItems.mapIndexed { idx, item ->
        if (item.discountPercentage > 0.0) 0.0 else {
            val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
            val effectiveUnitPrice = if (promoUnitPrice != null && !item.isPriceModified) promoUnitPrice else item.unitPriceTtc
            val pct = promoAnalysis.lineDiscounts[idx] ?: 0.0
            (effectiveUnitPrice * item.quantity) * (pct / 100.0)
        }
    }.sum()
    val promoDiscountAmount = autoLinePromoDiscountAmount
    val globalRemisePercent = globalRemisePercentStr.toDoubleOrNull() ?: 0.0
    val globalRemiseMontant = globalRemiseMontantStr.toDoubleOrNull() ?: 0.0
    val netAfterLineDiscounts = (grossTotalTtc - manualLineDiscountAmount - promoDiscountAmount).coerceAtLeast(0.0)
    val manualDiscountAmount = manualLineDiscountAmount + (netAfterLineDiscounts * (globalRemisePercent / 100.0)) + globalRemiseMontant

    // Prevent double deduction if globalRemisePercent or globalRemiseMontant covers the promo discount/voucher
    val isPromoInRemise = selectedPromoId != "NONE" && selectedPromoId != "AUTO" && globalRemisePercent >= (promoAnalysis.appliedPromotions.firstOrNull()?.discountPercent ?: 0.0)
    val effectivePromoDiscount = if (isPromoInRemise) 0.0 else promoDiscountAmount
    val isVoucherInRemise = globalRemiseMontant >= promoAnalysis.voucherDiscount
    val effectiveVoucherDiscount = if (isVoucherInRemise) 0.0 else promoAnalysis.voucherDiscount

    val totalDiscountAmount = effectivePromoDiscount + manualDiscountAmount
    val voucherDiscount = effectiveVoucherDiscount

    val netTotalTtc = (grossTotalTtc - totalDiscountAmount - voucherDiscount).coerceAtLeast(0.0)
    val totalHt = netTotalTtc / 1.20
    val totalTva = netTotalTtc - totalHt

    // PROMO-ALL-02 : appartenance à la famille par code famille exact (identique Web)
    val isProductInPromoFamily: (Product, Promotion) -> Boolean = { prod, promo ->
        PromotionEngine.productBelongsToPromoFamily(prod, promo)
    }

    val applyPromotionToOrder: (Promotion) -> Unit = { promo ->
        familyPromoSelectedProduct = null
        // PROMO-ALL-02: Pour une promotion liée à une famille, ne sélectionner aucun produit automatiquement
        if (promo.targetType == PromoTargetType.FAMILY) {
            val defaultCtns = if (promo.tiers.isNotEmpty()) {
                val valid = promo.tiers.filter { it.discountPercent > 0 || it.freeQuantity > 0 || it.freeGifts.isNotEmpty() || it.voucherAmount > 0 || (promo.type == PromotionType.TYPE_5 && (it.unitPrice ?: 0.0) > 0.0) }
                val t = valid.firstOrNull() ?: promo.tiers.first()
                (if (t.min > 0.0) t.min else t.threshold.toDouble()).toInt().coerceAtLeast(1)
            } else promo.threshold.toInt().coerceAtLeast(1)
            familyPromoCartonsInput = if (promo.type == PromotionType.TYPE_4) "1" else defaultCtns.toString()
        } else {
        // 1. Locate the target product in catalog (PRODUCT promos uniquement)
        val targetProduct = products.find { p ->
            p.id == promo.targetProductId ||
            p.reference == promo.targetProductRef ||
            (promo.targetProductRefs.isNotEmpty() && promo.targetProductRefs.any { r -> r.equals(p.reference, ignoreCase = true) || r.equals(p.code, ignoreCase = true) || r.equals(p.id, ignoreCase = true) }) ||
            (promo.targetProductRef != null && p.code.equals(promo.targetProductRef, ignoreCase = true)) ||
            (promo.targetProductName != null && p.name.contains(promo.targetProductName!!, ignoreCase = true)) ||
            (promo.targetProductRef != null && p.name.contains(promo.targetProductRef!!, ignoreCase = true))
        } ?: products.find { p ->
            (promo.targetProductRefs.isNotEmpty() && promo.targetProductRefs.any { r -> r.equals(p.reference, ignoreCase = true) || r.equals(p.code, ignoreCase = true) }) ||
            promo.name.contains(p.name, ignoreCase = true) ||
            (p.reference.isNotBlank() && promo.name.contains(p.reference, ignoreCase = true))
        }

        val upb = targetProduct?.unitsPerBox ?: 12

        // Required quantity in UNITS
        val targetThreshold: Double = if (promo.tiers.isNotEmpty()) {
            val valid = promo.tiers.filter { it.discountPercent > 0 || it.freeQuantity > 0 || it.voucherAmount > 0 || (promo.type == PromotionType.TYPE_5 && (it.unitPrice ?: 0.0) > 0.0) }
            if (valid.isNotEmpty()) {
                if (valid.first().min > 0.0) valid.first().min else valid.first().threshold.toDouble()
            } else {
                if (promo.tiers.first().min > 0.0) promo.tiers.first().min else promo.tiers.first().threshold.toDouble()
            }
        } else {
            promo.threshold
        }

        val requiredUnits = if (promo.type == PromotionType.TYPE_4) {
            val price = targetProduct?.unitPriceTtc ?: 100.0
            val targetFam = PromotionEngine.normalizeFamily(promo.targetFamily)
            val currentFamAmt = selectedItems.sumOf { item ->
                val meta = products.find { it.id == item.productId || it.reference == item.productReference }
                if (PromotionEngine.normalizeFamily(meta?.categoryId) == targetFam) {
                    item.unitPriceTtc * item.quantity
                } else 0.0
            }
            val missing = maxOf(0.0, targetThreshold - currentFamAmt)
            val needed = if (missing > 0.0) missing else targetThreshold
            kotlin.math.ceil(needed / if (price > 0) price else 100.0).toInt().coerceAtLeast(1)
        } else {
            val reqCartons = targetThreshold.toInt().coerceAtLeast(1)
            reqCartons * upb
        }

        // Free quantity in UNITS (CMD-01: convert free cartons to free units)
        val freeCartons = if (promo.type == PromotionType.TYPE_2) {
            if (promo.tiers.isNotEmpty()) promo.tiers.first().freeQuantity else promo.freeQuantity.coerceAtLeast(1)
        } else 0
        val freeUnits = freeCartons * upb

        // Discount & Voucher
        val discountPct = if (promo.tiers.isNotEmpty()) {
            promo.tiers.first().discountPercent
        } else {
            promo.discountPercent
        }
        val voucherAmt = promo.voucherAmount

        // 2. Add or update target product in selectedItems
        if (targetProduct != null) {
            val existingIdx = selectedItems.indexOfFirst { it.productId == targetProduct.id || it.productReference == targetProduct.reference }
            if (existingIdx >= 0) {
                selectedItems = selectedItems.mapIndexed { idx, itm ->
                    if (idx == existingIdx) {
                        val newQty = if (promo.type == PromotionType.TYPE_4) itm.quantity + requiredUnits else maxOf(itm.quantity, requiredUnits)
                        val newFree = if (promo.type == PromotionType.TYPE_2 && promo.freeItemType == FreeItemType.SAME_PRODUCT) maxOf(itm.freeQuantity, freeUnits) else itm.freeQuantity
                        itm.copy(quantity = newQty, freeQuantity = newFree, unitsPerBox = upb, promoTag = promo.name)
                    } else itm
                }
            } else {
                val newItem = OrderItem(
                    productId = targetProduct.id,
                    productName = targetProduct.name,
                    productReference = targetProduct.reference,
                    quantity = requiredUnits,
                    freeQuantity = if (promo.type == PromotionType.TYPE_2 && promo.freeItemType == FreeItemType.SAME_PRODUCT) freeUnits else 0,
                    unitPriceTtc = targetProduct.unitPriceTtc,
                    unitsPerBox = upb,
                    promoTag = promo.name
                )
                val updatedList = selectedItems.toMutableList()
                updatedList.add(newItem)

                // If DIFFERENT_PRODUCT for free item
                if (promo.type == PromotionType.TYPE_2 && promo.freeItemType == FreeItemType.DIFFERENT_PRODUCT && freeUnits > 0) {
                    val giftRefs = if (promo.freeProductRefs.isNotEmpty()) promo.freeProductRefs else listOfNotNull(promo.freeProductRef ?: promo.freeProductId)
                    giftRefs.forEach { fRef ->
                        val freeProd = products.find { it.id == fRef || it.reference.equals(fRef, ignoreCase = true) }
                        if (freeProd != null) {
                            val fUpb = if (freeProd.unitsPerBox > 0) freeProd.unitsPerBox else 12
                            val fUnits = freeCartons * fUpb
                            updatedList.add(
                                OrderItem(
                                    productId = freeProd.id,
                                    productName = freeProd.name,
                                    productReference = freeProd.reference,
                                    quantity = 0,
                                    freeQuantity = fUnits,
                                    unitPriceTtc = 0.0,
                                    unitsPerBox = fUpb,
                                    promoTag = "Cadeau: ${promo.name}"
                                )
                            )
                        }
                    }
                }
                selectedItems = updatedList
            }
        }

        // 3. Apply features of the offer to Step 6 Remise Commerciale Globale / Manuelle
        if (discountPct > 0) {
            globalRemisePercentStr = if (discountPct % 1.0 == 0.0) discountPct.toInt().toString() else discountPct.toString()
            globalRemiseMontantStr = ""
        } else if (voucherAmt > 0) {
            globalRemiseMontantStr = if (voucherAmt % 1.0 == 0.0) voucherAmt.toInt().toString() else voucherAmt.toString()
            globalRemisePercentStr = "0"
        }
        }
    }

    val userFreeItemsCount = selectedItems.sumOf { item ->
        val earnedFreeItem = promoAnalysis.freeItems.find { it.productId == item.productId || it.productReference == item.productReference }
        if (earnedFreeItem != null && earnedFreeItem.freeQuantity > 0) {
            earnedFreeItem.freeQuantity
        } else if (item.freeQuantity > 0) {
            item.freeQuantity
        } else if (isEditMode && item.quantity == item.initialQuantity && item.initialFreeQuantity > 0) {
            item.initialFreeQuantity
        } else {
            0
        }
    }
    val promoFreeItemsCount = promoAnalysis.freeItems
        .filter { fi -> !selectedItems.any { it.productId == fi.productId || it.productReference == fi.productReference } }
        .sumOf { it.freeQuantity }
    val totalFreeItemsCount = userFreeItemsCount + promoFreeItemsCount

    Scaffold(
        topBar = {
            BardahlHeader(
                title = if (isEditMode) "Modification Bon de Commande" else "Création Bon de Commande",
                subtitle = if (isEditMode) "Modification commande N° ${orderToEdit?.orderNumber}" else "Série, Client, Paiement, Expédition, Promos & Remise Globale"
            )
        },
        containerColor = DarkBackground
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Step 0: Numéro de Série (Modifiable)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Numéro de Série (Modifiable)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    Icon(Icons.Default.Pin, contentDescription = null, tint = BardahlYellow)
                }
                Spacer(modifier = Modifier.height(6.dp))

                OutlinedTextField(
                    value = customOrderNumber,
                    onValueChange = { customOrderNumber = it },
                    placeholder = {
                        Text(
                            text = suggestedOrderNumber,
                            color = TextSecondaryDark.copy(alpha = 0.45f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    label = { Text("N° de Série du Bon de Commande", color = TextSecondaryDark, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BardahlYellow,
                        unfocusedBorderColor = BardahlCardBorder,
                        focusedTextColor = TextPrimaryDark,
                        unfocusedTextColor = TextPrimaryDark
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Step 1: Select Client Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("1. Sélectionner le Client *", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    if (!isAdmin) {
                        Text(
                            text = "${visibleClients.size} client(s) assigné(s)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondaryDark
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (selectedClient == null) {
                    val filteredClients = if (clientSearch.isBlank()) visibleClients.take(50)
                    else visibleClients.filter {
                        it.companyName.contains(clientSearch, ignoreCase = true) ||
                        it.ifCode.contains(clientSearch, ignoreCase = true) ||
                        it.ice.contains(clientSearch, ignoreCase = true) ||
                        it.city.contains(clientSearch, ignoreCase = true)
                    }.take(50)

                    OutlinedTextField(
                        value = clientSearch,
                        onValueChange = { clientSearch = it },
                        placeholder = { Text("Rechercher par nom, code ou ville...", fontSize = 12.sp, color = TextSecondaryDark) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BardahlYellow) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BardahlYellow,
                            unfocusedBorderColor = BardahlCardBorder,
                            focusedTextColor = TextPrimaryDark,
                            unfocusedTextColor = TextPrimaryDark
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    if (filteredClients.isEmpty()) {
                        Text("Aucun client trouvé.", fontSize = 12.sp, color = TextSecondaryDark)
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredClients) { client ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(DarkSurface)
                                        .clickable { selectedClient = client }
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(client.companyName, color = TextPrimaryDark, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Code: ${client.ifCode.ifBlank { "-" }} | ICE: ${client.ice}",
                                            color = TextSecondaryDark,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Text(client.city, color = BardahlYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(selectedClient!!.companyName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimaryDark)
                            Text("ICE: ${selectedClient!!.ice} | ${selectedClient!!.city}", fontSize = 11.sp, color = TextSecondaryDark)
                        }
                        IconButton(onClick = { selectedClient = null; clientSearch = "" }) {
                            Icon(Icons.Default.Edit, contentDescription = "Changer", tint = BardahlYellow)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Step 2: Select Payment Method (Includes Carte Bancaire)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("2. Mode de Paiement", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    Icon(Icons.Default.Payments, contentDescription = null, tint = BardahlYellow)
                }
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Chèque", "Virement", "Carte Bancaire", "Espèces", "Traite").forEach { method ->
                        val isSelected = selectedPaymentMethod == method
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedPaymentMethod = method },
                            label = { Text(method, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (isSelected) BardahlBlack else Color.White) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BardahlYellow,
                                selectedLabelColor = BardahlBlack,
                                containerColor = DarkSurface,
                                labelColor = Color.White
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = BardahlCardBorder,
                                selectedBorderColor = BardahlYellow
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Step 3: Select Shipping Method (Mode d'Expédition)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("3. Mode d'Expédition", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    Icon(Icons.Default.LocalShipping, contentDescription = null, tint = BardahlYellow)
                }
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Transport Bardahl", "Livraison Client", "Enlèvement Magasin", "Transporteur Externe").forEach { exp ->
                        val isSelected = selectedModeExpedition == exp
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedModeExpedition = exp },
                            label = { Text(exp, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSelected) BardahlBlack else Color.White) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BardahlYellow,
                                selectedLabelColor = BardahlBlack,
                                containerColor = DarkSurface,
                                labelColor = Color.White
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = BardahlCardBorder,
                                selectedBorderColor = BardahlYellow
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Step 4: Add Products & Manage Promos / Free Units
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("4. Articles & Gratuités *", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    Button(
                        onClick = { showProductBrowser = true },
                        colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ajouter Produit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (selectedItems.isEmpty()) {
                    Text("Aucun article dans ce Bon de Commande. Cliquez sur 'Ajouter Produit' pour choisir les quantités.", fontSize = 12.sp, color = TextSecondaryDark)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        selectedItems.forEachIndexed { idx, item ->
                            val earnedFreeItem = promoAnalysis.freeItems.find { it.productId == item.productId || it.productReference == item.productReference }
                            val hasAutoPromoGift = earnedFreeItem != null && earnedFreeItem.freeQuantity > 0
                            val catalogMeta = products.find { it.id == item.productId || it.reference == item.productReference }
                            val upb = (catalogMeta?.unitsPerBox ?: (if (item.unitsPerBox > 0) item.unitsPerBox else 12)).coerceAtLeast(1)
                            val cartons = item.quantity / upb

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkSurface)
                                    .border(1.dp, if (item.quantity == 0 && item.freeQuantity > 0) StatusDelivered.copy(alpha = 0.5f) else BardahlCardBorder, RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                // Row 1: Nom produit, Réf, Cond & Bouton Supprimer (Rouge)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.productName,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimaryDark,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Réf: ${item.productReference} • Cond: ${upb} un./ctn",
                                            fontSize = 10.sp,
                                            color = TextSecondaryDark
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            selectedItems = selectedItems.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Supprimer",
                                            tint = StatusCancelled,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                // Row 2: Prix Unitaire TTC Modifiable (PRIX-01) & Gratuités
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // PRIX-01 + NEW-03: Bouton interactif pour modifier le prix unitaire TTC (ou tarif dégressif Type 5)
                                    val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
                                    val isDegressifApplied = promoUnitPrice != null && !item.isPriceModified
                                    val effectiveUnitPrice = if (isDegressifApplied) promoUnitPrice!! else item.unitPriceTtc
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isDegressifApplied) StatusDelivered.copy(alpha = 0.16f) else Color(0xFF2B313E))
                                            .border(1.dp, if (isDegressifApplied) StatusDelivered else BardahlYellow.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                            .clickable {
                                                itemIndexToEditPrice = idx
                                                tempPriceInput = if (effectiveUnitPrice % 1.0 == 0.0) effectiveUnitPrice.toInt().toString() else effectiveUnitPrice.toString()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Default.Edit, contentDescription = null, tint = if (isDegressifApplied) StatusDelivered else BardahlYellow, modifier = Modifier.size(12.dp))
                                            Text(
                                                text = "${String.format(java.util.Locale.US, "%.2f", effectiveUnitPrice)} DH TTC" + (if (isDegressifApplied) " (Dégressif)" else ""),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isDegressifApplied) StatusDelivered else BardahlYellow
                                            )
                                        }
                                    }

                                    // Gratuités Auto ou Manuel
                                    if (earnedFreeItem != null && earnedFreeItem.freeQuantity > 0) {
                                        Text(
                                            text = "🔒 +${earnedFreeItem.freeQuantity} Offert(s)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = StatusDelivered
                                        )
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Gratuit: ", fontSize = 11.sp, color = TextSecondaryDark)
                                            IconButton(
                                                onClick = {
                                                    selectedItems = selectedItems.mapIndexed { i, itm ->
                                                        if (i == idx) itm.copy(freeQuantity = (itm.freeQuantity - 1).coerceAtLeast(0)) else itm
                                                    }
                                                },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Moins gratuit", tint = if (item.freeQuantity > 0) StatusDelivered else TextSecondaryDark, modifier = Modifier.size(16.dp))
                                            }
                                            Text(
                                                text = "${item.freeQuantity}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (item.freeQuantity > 0) StatusDelivered else TextPrimaryDark,
                                                modifier = Modifier.padding(horizontal = 2.dp)
                                            )
                                            IconButton(
                                                onClick = {
                                                    selectedItems = selectedItems.mapIndexed { i, itm ->
                                                        if (i == idx) itm.copy(freeQuantity = itm.freeQuantity + 1) else itm
                                                    }
                                                },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(Icons.Default.AddCircleOutline, contentDescription = "Plus gratuit", tint = StatusDelivered, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                // Row 3: Sélecteurs interactifs Cartons et Unités (comme sur le Web et Devis)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Cartons Stepper & Direct Click
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Cartons: ", fontSize = 11.sp, color = TextSecondaryDark)
                                        IconButton(
                                            onClick = {
                                                if (cartons > 0) {
                                                    val minAllowed = if (item.freeQuantity > 0 || hasAutoPromoGift) 0 else 1
                                                    val newQty = (item.quantity - upb).coerceAtLeast(minAllowed)
                                                    selectedItems = selectedItems.mapIndexed { i, itm ->
                                                        if (i == idx) itm.copy(quantity = newQty) else itm
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.RemoveCircleOutline,
                                                contentDescription = "Moins Cartons",
                                                tint = if (cartons > 0) BardahlYellow else TextSecondaryDark,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF2B313E))
                                                .border(1.dp, BardahlYellow.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                                .clickable {
                                                    itemToEditIndex = idx
                                                    editCartonsInput = cartons.toString()
                                                    editUnitsInput = item.quantity.toString()
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "$cartons Ctn",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = BardahlYellow
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                val newQty = item.quantity + upb
                                                selectedItems = selectedItems.mapIndexed { i, itm ->
                                                    if (i == idx) itm.copy(quantity = newQty) else itm
                                                }
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.AddCircleOutline,
                                                contentDescription = "Plus Cartons",
                                                tint = BardahlYellow,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    // Unités Stepper & Direct Click
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Unités: ", fontSize = 11.sp, color = TextSecondaryDark)
                                        IconButton(
                                            onClick = {
                                                val minAllowed = if (item.freeQuantity > 0 || hasAutoPromoGift) 0 else 1
                                                if (item.quantity > minAllowed) {
                                                    selectedItems = selectedItems.mapIndexed { i, itm ->
                                                        if (i == idx) itm.copy(quantity = item.quantity - 1) else itm
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.RemoveCircleOutline,
                                                contentDescription = "Moins Unités",
                                                tint = if (item.quantity > 0) Color(0xFF007AFF) else TextSecondaryDark,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF1E2838))
                                                .border(1.dp, Color(0xFF007AFF).copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                                .clickable {
                                                    itemToEditIndex = idx
                                                    editCartonsInput = cartons.toString()
                                                    editUnitsInput = item.quantity.toString()
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${item.quantity} Un.",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Black,
                                                color = Color(0xFF5AC8FA)
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                selectedItems = selectedItems.mapIndexed { i, itm ->
                                                    if (i == idx) itm.copy(quantity = itm.quantity + 1) else itm
                                                }
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.AddCircleOutline,
                                                contentDescription = "Plus Unités",
                                                tint = Color(0xFF007AFF),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                // Row 4: Remise % et Montant Net Ligne TTC (NEW-01 + PROMO-MOB-01 + NEW-03)
                                val rowPromoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
                                val rowEffectiveUnitPrice = if (rowPromoUnitPrice != null && !item.isPriceModified) rowPromoUnitPrice else item.unitPriceTtc
                                val autoPromoDiscount = promoAnalysis.lineDiscounts[idx] ?: 0.0
                                val effectiveDiscountPct = if (item.discountPercentage > 0.0) item.discountPercentage else autoPromoDiscount
                                val effectiveLineTotalTtc = (rowEffectiveUnitPrice * item.quantity) * (1.0 - effectiveDiscountPct / 100.0)
                                val isAutoPromoDiscount = item.discountPercentage == 0.0 && autoPromoDiscount > 0.0
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Remise % Button Chip (NEW-01: dialogue de saisie libre sans limite 20%)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                when {
                                                    item.discountPercentage > 0 -> Color(0xFF007AFF).copy(alpha = 0.2f)
                                                    isAutoPromoDiscount -> StatusDelivered.copy(alpha = 0.18f)
                                                    else -> Color(0xFF222834)
                                                }
                                            )
                                            .border(
                                                1.dp,
                                                when {
                                                    item.discountPercentage > 0 -> Color(0xFF007AFF)
                                                    isAutoPromoDiscount -> StatusDelivered
                                                    else -> BardahlCardBorder
                                                },
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable {
                                                itemIndexToEditRemise = idx
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        val pctLabel = String.format(java.util.Locale.US, "%.1f", effectiveDiscountPct).removeSuffix(".0")
                                        Text(
                                            text = when {
                                                item.discountPercentage > 0.0 -> "-$pctLabel%"
                                                isAutoPromoDiscount -> "-$pctLabel% (Auto)"
                                                else -> "Remise %"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                item.discountPercentage > 0.0 -> Color(0xFF007AFF)
                                                isAutoPromoDiscount -> StatusDelivered
                                                else -> TextSecondaryDark
                                            }
                                        )
                                    }

                                    Text(
                                        text = "Total: ${String.format(java.util.Locale.US, "%.2f DH TTC", effectiveLineTotalTtc)}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black,
                                        color = BardahlYellow
                                    )
                                }
                            }
                        }

                        // LIG-02: Affichage des cadeaux promotionnels distincts calculés automatiquement
                        val distinctGifts = promoAnalysis.freeItems.filter { fi ->
                            !selectedItems.any { it.productId == fi.productId || it.productReference == fi.productReference }
                        }
                        if (distinctGifts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Cadeaux Promotionnels Distincts (Offerts) :", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                            distinctGifts.forEach { gift ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF132A1C))
                                        .border(1.dp, StatusDelivered.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("🎁 ${gift.productName}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                        Text("Réf: ${gift.productReference} • Article Offert Automatiquement", fontSize = 10.sp, color = TextSecondaryDark)
                                        Text("+${gift.freeQuantity} Unité(s) Gratuite(s) (0.00 DH)", fontSize = 11.sp, fontWeight = FontWeight.Black, color = StatusDelivered)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(StatusDelivered.copy(alpha = 0.2f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("🔒 Cadeau Auto", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Step 5: Promotions & Offres Commerciales
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "5. Promotions & Offres Commerciales",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = BardahlYellow
                    )
                    if (selectedPromoId == "AUTO") {
                        Text(
                            "Mode Auto",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = StatusDelivered
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Choisissez une offre commerciale active ou laissez l'application détecter automatiquement les remises et gratuités éligibles :",
                    fontSize = 11.sp,
                    color = TextSecondaryDark
                )
                Spacer(modifier = Modifier.height(8.dp))

                var promoMenuExpanded by remember { mutableStateOf(false) }
                val selectedPromoObj = promotions.find { it.id == selectedPromoId }
                val selectedLabel = when (selectedPromoId) {
                    "AUTO" -> "✨ Application Automatique (Meilleure offre)"
                    "NONE" -> "🚫 Aucune Promotion (Tarifs catalogue standards)"
                    else -> selectedPromoObj?.name ?: "Promotion ($selectedPromoId)"
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(DarkSurface)
                            .border(1.dp, if (selectedPromoId != "NONE") BardahlYellow else BardahlCardBorder, RoundedCornerShape(8.dp))
                            .clickable { promoMenuExpanded = true }
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedLabel,
                                color = if (selectedPromoId == "AUTO") BardahlYellow else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = BardahlYellow)
                        }
                    }

                    DropdownMenu(
                        expanded = promoMenuExpanded,
                        onDismissRequest = { promoMenuExpanded = false },
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .background(DarkSurface)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("✨ Application Automatique", fontWeight = FontWeight.Bold, color = BardahlYellow, fontSize = 13.sp)
                                    Text("Détecte et applique les remises et cadeaux selon le panier", color = TextSecondaryDark, fontSize = 10.sp)
                                }
                            },
                            onClick = {
                                selectedPromoId = "AUTO"
                                promoMenuExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("🚫 Aucune Promotion", fontWeight = FontWeight.Bold, color = StatusCancelled, fontSize = 13.sp)
                                    Text("Tarifs catalogue standards sans remises promotionnelles", color = TextSecondaryDark, fontSize = 10.sp)
                                }
                            },
                            onClick = {
                                selectedPromoId = "NONE"
                                promoMenuExpanded = false
                                globalRemisePercentStr = "0"
                                globalRemiseMontantStr = ""
                            }
                        )
                        if (promotions.isNotEmpty()) {
                            HorizontalDivider(color = BardahlCardBorder, modifier = Modifier.padding(vertical = 4.dp))
                            promotions.filter { it.isActive }.forEach { promo ->
                                val famList = if (promo.targetType == PromoTargetType.FAMILY) com.bardahl.maroc.util.PromotionEngine.getTargetFamilyList(promo) else emptyList()
                                val targetStr = if (promo.targetType == PromoTargetType.FAMILY) {
                                    if (famList.size > 1) "Familles ${famList.joinToString(", ")}" else "Famille ${famList.firstOrNull() ?: promo.targetFamily ?: ""}"
                                } else (promo.targetProductName ?: promo.targetProductRef ?: "")
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(promo.name, fontWeight = FontWeight.Bold, color = TextPrimaryDark, fontSize = 12.sp)
                                            Text("Cible: $targetStr • Seuil: ${promo.threshold.toInt()}", color = TextSecondaryDark, fontSize = 10.sp)
                                        }
                                    },
                                    onClick = {
                                        selectedPromoId = promo.id
                                        promoMenuExpanded = false
                                        applyPromotionToOrder(promo)
                                    }
                                )
                            }
                        }
                    }
                }

                // PROMO-ALL-02: Sélecteur manuel de produit filtré par famille lorsqu'une promotion Famille est sélectionnée
                val selectedOrderPromoObj = promotions.find { it.id == selectedPromoId }
                if (selectedOrderPromoObj != null && selectedOrderPromoObj.targetType == PromoTargetType.FAMILY) {
                    val familyProducts = PromotionEngine.productsForFamilyPromo(products, selectedOrderPromoObj)
                    val famList = PromotionEngine.getTargetFamilyList(selectedOrderPromoObj)
                    val famLabel = if (famList.isNotEmpty()) famList.joinToString(", ") else (selectedOrderPromoObj.targetFamily ?: "Famille")
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BardahlYellow.copy(alpha = 0.08f))
                            .border(1.dp, BardahlYellow.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "🏷️ Choisir un produit de la famille ($famLabel) — ${familyProducts.size} réf.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = BardahlYellow
                            )
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { familyPromoDropdownExpanded = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = DarkSurface, contentColor = TextPrimaryDark),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BardahlCardBorder),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = familyPromoSelectedProduct?.let { "[${it.reference}] ${it.name}" } ?: "-- Sélectionner un produit de la famille --",
                                            fontSize = 11.sp,
                                            color = if (familyPromoSelectedProduct != null) Color.White else TextSecondaryDark,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = BardahlYellow)
                                    }
                                }
                                DropdownMenu(
                                    expanded = familyPromoDropdownExpanded,
                                    onDismissRequest = { familyPromoDropdownExpanded = false },
                                    modifier = Modifier.background(DarkSurface).heightIn(max = 260.dp)
                                ) {
                                    if (familyProducts.isEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Aucun produit trouvé dans cette famille", fontSize = 11.sp, color = TextSecondaryDark) },
                                            onClick = { familyPromoDropdownExpanded = false }
                                        )
                                    } else {
                                        familyProducts.forEach { fp ->
                                            DropdownMenuItem(
                                                text = { Text("[${fp.reference}] ${fp.name} (${fp.unitPriceTtc} DH)", fontSize = 11.sp, color = TextPrimaryDark) },
                                                onClick = {
                                                    familyPromoSelectedProduct = fp
                                                    familyPromoDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = familyPromoCartonsInput,
                                    onValueChange = { familyPromoCartonsInput = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("Cartons", fontSize = 10.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = BardahlYellow,
                                        unfocusedBorderColor = BardahlCardBorder,
                                        focusedTextColor = TextPrimaryDark,
                                        unfocusedTextColor = TextPrimaryDark
                                    )
                                )
                                Button(
                                    onClick = {
                                        val chosen = familyPromoSelectedProduct
                                        if (chosen == null) {
                                            Toast.makeText(context, "Veuillez sélectionner un produit de la famille.", Toast.LENGTH_SHORT).show()
                                        } else if (!isProductInPromoFamily(chosen, selectedOrderPromoObj)) {
                                            Toast.makeText(context, "Refusé : ce produit n'appartient pas à la famille de la promotion.", Toast.LENGTH_LONG).show()
                                        } else {
                                            val upb = if (chosen.unitsPerBox > 0) chosen.unitsPerBox else 12
                                            val ctns = (familyPromoCartonsInput.toIntOrNull() ?: 1).coerceAtLeast(1)
                                            val addUnits = ctns * upb
                                            val existingIdx = selectedItems.indexOfFirst { it.productId == chosen.id || it.productReference == chosen.reference }
                                            selectedItems = if (existingIdx >= 0) {
                                                selectedItems.mapIndexed { idx, itm ->
                                                    if (idx == existingIdx) itm.copy(quantity = itm.quantity + addUnits, promoTag = selectedOrderPromoObj.name) else itm
                                                }
                                            } else {
                                                selectedItems + OrderItem(
                                                    productId = chosen.id,
                                                    productName = chosen.name,
                                                    productReference = chosen.reference,
                                                    quantity = addUnits,
                                                    unitPriceTtc = chosen.unitPriceTtc,
                                                    unitsPerBox = upb,
                                                    promoTag = selectedOrderPromoObj.name
                                                )
                                            }
                                            familyPromoSelectedProduct = null
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("+ Ajouter", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Status card for specifically chosen promotion
                if (promoAnalysis.selectedPromoStatus != null) {
                    val status = promoAnalysis.selectedPromoStatus
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (status.isReached) StatusDelivered.copy(alpha = 0.15f) else Color(0xFFFF9500).copy(alpha = 0.15f))
                            .border(1.dp, if (status.isReached) StatusDelivered else Color(0xFFFF9500), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (status.isReached) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (status.isReached) StatusDelivered else Color(0xFFFF9500),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                if (status.isReached) {
                                    Text(
                                        "🎉 Condition Atteinte !",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = StatusDelivered
                                    )
                                    Text(
                                        "Bénéfices de l'offre appliqués à la commande (${status.currentValue.toInt()}/${status.threshold.toInt()} ${status.unitLabel})",
                                        fontSize = 11.sp,
                                        color = TextPrimaryDark
                                    )
                                } else {
                                    Text(
                                        "⚠️ Condition Non Atteinte",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = Color(0xFFFF9500)
                                    )
                                    Text(
                                        "Il manque ${status.missingValue.toInt()} ${status.unitLabel} sur ${status.targetLabel} pour débloquer cette offre (actuel: ${status.currentValue.toInt()} / seuil: ${status.threshold.toInt()})",
                                        fontSize = 11.sp,
                                        color = TextPrimaryDark
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Button(
                                        onClick = { applyPromotionToOrder(status.promo) },
                                        colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("⚡ Activer l'offre automatiquement", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Section 16: Conflit / Choix du commercial en cas de promotions concurrentes
            if (promoAnalysis.conflicts.isNotEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = Color(0xFFFF9500)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFF9500), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Choix de la Promotion (Plusieurs offres applicables)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9500))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Deux promotions ne peuvent pas être cumulées sur le même produit / famille. Veuillez choisir l'offre souhaitée :", fontSize = 11.sp, color = TextSecondaryDark)
                    Spacer(modifier = Modifier.height(8.dp))

                    promoAnalysis.conflicts.forEach { conflict ->
                        Text("${conflict.targetDisplay} :", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            conflict.options.forEach { opt ->
                                val isChosen = (conflict.chosenPromoId ?: commercialPromoChoices[conflict.targetKey] ?: conflict.options.first().promo.id) == opt.promo.id
                                FilterChip(
                                    selected = isChosen,
                                    onClick = {
                                        commercialPromoChoices = commercialPromoChoices + (conflict.targetKey to opt.promo.id)
                                    },
                                    label = {
                                        val extra = if (opt.discountPercent > 0) " (${opt.discountPercent.toInt()}%)" else ""
                                        val gift = if (opt.freeQuantity > 0) " +${opt.freeQuantity} gratuit" else ""
                                        val bon = if (opt.voucherAmount > 0) " +${opt.voucherAmount.toInt()} DH bon" else ""
                                        Text("${opt.promo.name}$extra$gift$bon", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isChosen) BardahlBlack else Color.White)
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BardahlYellow,
                                        selectedLabelColor = BardahlBlack,
                                        containerColor = DarkSurface,
                                        labelColor = Color.White
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Section 11: Affichage des promotions appliquées automatiquement
            if (promoAnalysis.appliedPromotions.isNotEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = StatusDelivered) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CardGiftcard, contentDescription = null, tint = StatusDelivered, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Promotions Appliquées (${promoAnalysis.appliedPromotions.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                        }
                        Text("Temps réel", fontSize = 10.sp, color = StatusDelivered, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    promoAnalysis.appliedPromotions.forEach { ap ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(DarkSurface)
                                .padding(8.dp)
                        ) {
                            Column {
                                Text(ap.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimaryDark)
                                Text("Cible: ${ap.targetDisplay} • Atteint: ${ap.conditionReached}", fontSize = 10.sp, color = TextSecondaryDark)
                                Row(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (ap.discountPercent > 0.0) {
                                        Text("Remise: ${ap.discountPercent}%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF007AFF))
                                    }
                                    if (!ap.giftSummary.isNullOrBlank()) {
                                        Text("🎁 ${ap.giftSummary}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                    }
                                    if (ap.voucherAmount > 0.0) {
                                        Text("Bon: -${String.format("%.2f DH", ap.voucherAmount)}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9500))
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Step 6: Remise Commerciale GLOBALE sur le Total (Non linéaire)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("6. Remise Commerciale Globale / Manuelle (Non linéaire)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("0", "5", "10", "15", "20", "25", "30", "35").forEach { pct ->
                        val isSelected = globalRemisePercentStr == pct && globalRemiseMontantStr.isBlank()
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                globalRemisePercentStr = pct
                                globalRemiseMontantStr = ""
                            },
                            label = { Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (isSelected) BardahlBlack else Color.White) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BardahlYellow,
                                selectedLabelColor = BardahlBlack,
                                containerColor = DarkSurface,
                                labelColor = Color.White
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = BardahlCardBorder,
                                selectedBorderColor = BardahlYellow
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = globalRemisePercentStr,
                        onValueChange = {
                            globalRemisePercentStr = it
                            globalRemiseMontantStr = ""
                        },
                        label = { Text("% Remise", fontSize = 11.sp, color = TextSecondaryDark) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BardahlYellow,
                            unfocusedBorderColor = BardahlCardBorder,
                            focusedTextColor = TextPrimaryDark,
                            unfocusedTextColor = TextPrimaryDark
                        )
                    )

                    OutlinedTextField(
                        value = globalRemiseMontantStr,
                        onValueChange = {
                            globalRemiseMontantStr = it
                            globalRemisePercentStr = "0"
                        },
                        label = { Text("Ou Montant Fixe (DH)", fontSize = 11.sp, color = TextSecondaryDark) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1.2f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BardahlYellow,
                            unfocusedBorderColor = BardahlCardBorder,
                            focusedTextColor = BardahlYellow,
                            unfocusedTextColor = BardahlYellow
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Step 7: Instructions de Livraison (Note promo manuelle supprimée)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("7. Instructions & Remarques de Livraison", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = remarqueInput,
                    onValueChange = { remarqueInput = it },
                    label = { Text("Instructions spécifiques de livraison", color = TextSecondaryDark, fontSize = 11.sp) },
                    placeholder = { Text("Ex: Livrer avant 12h, contacter le magasinier...", color = TextSecondaryDark.copy(alpha = 0.5f), fontSize = 11.sp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BardahlYellow,
                        unfocusedBorderColor = BardahlCardBorder,
                        focusedTextColor = TextPrimaryDark,
                        unfocusedTextColor = TextPrimaryDark
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Calculation Summary Card
            GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = BardahlYellow) {
                Text("Récapitulatif Financier Bon de Commande", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimaryDark)
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Mode de Règlement", color = TextSecondaryDark, fontSize = 13.sp)
                    Text(selectedPaymentMethod, color = BardahlYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Mode d'Expédition", color = TextSecondaryDark, fontSize = 13.sp)
                    Text(selectedModeExpedition, color = BardahlYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Montant Brut TTC", color = TextSecondaryDark, fontSize = 13.sp)
                    Text(String.format("%.2f DH", grossTotalTtc), color = TextPrimaryDark, fontSize = 13.sp)
                }

                if (totalFreeItemsCount > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("🎁 Articles Gratuits (Offerts)", color = StatusDelivered, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("+$totalFreeItemsCount Unité(s) (0.00 DH)", color = StatusDelivered, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (effectivePromoDiscount > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Remise Promotionnelle Automatique", color = Color(0xFF007AFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(String.format("-%.2f DH", effectivePromoDiscount), color = Color(0xFF007AFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (manualDiscountAmount > 0) {
                    val discountLabel = if (globalRemisePercent > 0) "Remise Commerciale Globale (${globalRemisePercent.toInt()}%)" else "Remise Commerciale Globale"
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(discountLabel, color = Color(0xFF007AFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(String.format("-%.2f DH", manualDiscountAmount), color = Color(0xFF007AFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (voucherDiscount > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bon d'Achat Immédiat (Section 6 & 7)", color = Color(0xFFFF9500), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(String.format("-%.2f DH", voucherDiscount), color = Color(0xFFFF9500), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total HT Net", color = TextSecondaryDark, fontSize = 13.sp)
                    Text(String.format("%.2f DH", totalHt), color = TextPrimaryDark, fontSize = 13.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TVA (20%)", color = TextSecondaryDark, fontSize = 13.sp)
                    Text(String.format("%.2f DH", totalTva), color = TextPrimaryDark, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = BardahlCardBorder)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TOTAL NET TTC À PAYER", color = BardahlYellow, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    Text(String.format("%.2f DH", netTotalTtc), color = BardahlYellow, fontSize = 16.sp, fontWeight = FontWeight.Black)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Submit Button
            Button(
                onClick = {
                    if (selectedClient != null && selectedItems.isNotEmpty()) {
                        val finalOrderNumber = customOrderNumber.ifBlank { suggestedOrderNumber }
                        val today = orderToEdit?.orderDate ?: java.time.LocalDate.now().toString()
                        val commIdToUse = if (currentUser?.role == UserRole.ADMIN) "e7fa1dfe-4bfc-49fb-82a6-142e4724942c" else commercialId
                        val commNameToUse = if (currentUser?.role == UserRole.ADMIN) "Créé par Administrateur" else commercialName

                        // PROMO-ALL-02 : contrôle d'appartenance à la famille avant validation
                        val manualFamilyPromo = promotions.find { it.id == selectedPromoId && it.targetType == PromoTargetType.FAMILY }
                        if (manualFamilyPromo != null) {
                            val outside = selectedItems.filter { it.promoTag == manualFamilyPromo.name }.filter { itm ->
                                val prod = products.find { p -> p.id == itm.productId || p.reference == itm.productReference }
                                !isProductInPromoFamily(prod ?: return@filter true, manualFamilyPromo)
                            }
                            if (outside.isNotEmpty()) {
                                Toast.makeText(context, "Refusé : ${outside.joinToString(", ") { it.productReference }} n'appartient pas à la famille de la promotion « ${manualFamilyPromo.name} ».", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                        }

                        // CMD-01 & LIG-01 & LIG-03 & PROMO-MOB-01: Conserver ou recalculer la quantité gratuite et la remise
                        val finalPurchasedItems = selectedItems.mapIndexed { idx, item ->
                            val promoDiscount = promoAnalysis.lineDiscounts[idx] ?: 0.0
                            val finalPct = if (item.discountPercentage > 0.0) item.discountPercentage else promoDiscount
                            val earnedFreeItem = promoAnalysis.freeItems.find { it.productId == item.productId || it.productReference == item.productReference }
                            val effectiveFree = if (earnedFreeItem != null && earnedFreeItem.freeQuantity > 0) {
                                earnedFreeItem.freeQuantity
                            } else if (item.freeQuantity > 0) {
                                item.freeQuantity
                            } else if (isEditMode && item.quantity == item.initialQuantity && item.initialFreeQuantity > 0) {
                                item.initialFreeQuantity
                            } else {
                                0
                            }
                            val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
                            val effectiveUnitPrice = if (promoUnitPrice != null && !item.isPriceModified) promoUnitPrice else item.unitPriceTtc
                            item.copy(unitPriceTtc = effectiveUnitPrice, discountPercentage = finalPct, freeQuantity = effectiveFree)
                        }

                        // CMD-01: Cleanly replace previous gifts rather than accumulating
                        val distinctPromoGifts = promoAnalysis.freeItems.filter { fi ->
                            !selectedItems.any { it.productId == fi.productId || it.productReference == fi.productReference }
                        }

                        val combinedItems = finalPurchasedItems + distinctPromoGifts
                        val autoPromoSummary = if (promoAnalysis.appliedPromotions.isNotEmpty()) {
                            promoAnalysis.appliedPromotions.joinToString(" | ") { it.name + (if (it.discountPercent > 0) " (${it.discountPercent.toInt()}%)" else "") + (if (it.giftSummary != null) " [${it.giftSummary}]" else "") + (if (it.voucherAmount > 0) " [Bon -${it.voucherAmount.toInt()} DH]" else "") }
                        } else ""
                        val finalPromoNote = if (selectedPromoId == "NONE") "" else autoPromoSummary

                        // PRIX-01: Anormal price detection
                        val isPriceAnormal = combinedItems.any { item ->
                            if (item.quantity <= 0 && item.freeQuantity > 0) return@any false
                            val catProd = products.find { it.id == item.productId || it.reference == item.productReference }
                            if (catProd != null) {
                                Math.abs(item.unitPriceTtc - catProd.unitPriceTtc) > 0.05
                            } else {
                                item.isPriceModified
                            }
                        }

                        if (isEditMode && orderToEdit != null) {
                            val updatedOrder = orderToEdit!!.copy(
                                clientName = selectedClient!!.companyName,
                                clientCity = selectedClient!!.city,
                                clientIce = selectedClient!!.ice,
                                clientId = selectedClient!!.id,
                                items = combinedItems,
                                paymentMethod = selectedPaymentMethod,
                                modeExpedition = selectedModeExpedition,
                                remarque = remarqueInput,
                                promoNote = finalPromoNote,
                                selectedPromoId = selectedPromoId,
                                remisePercent = globalRemisePercent,
                                remiseMontant = globalRemiseMontant,
                                voucherDiscount = voucherDiscount,
                                totalFreeItems = totalFreeItemsCount,
                                totalHt = totalHt,
                                totalDiscount = totalDiscountAmount,
                                totalTva = totalTva,
                                totalTtc = netTotalTtc,
                                hasAnormalPrice = isPriceAnormal
                            )
                            orderViewModel.updateOrder(updatedOrder)
                            Toast.makeText(context, "Bon de Commande ${updatedOrder.orderNumber} modifié avec succès!", Toast.LENGTH_LONG).show()
                            onOrderCreated()
                        } else {
                            val newOrder = Order(
                                id = java.util.UUID.randomUUID().toString(),
                                orderNumber = finalOrderNumber,
                                commercialId = commIdToUse,
                                commercialName = commNameToUse,
                                clientId = selectedClient!!.id,
                                clientName = selectedClient!!.companyName,
                                clientCity = selectedClient!!.city,
                                clientIce = selectedClient!!.ice,
                                orderDate = today,
                                status = OrderStatus.VALIDATED,
                                items = combinedItems,
                                paymentMethod = selectedPaymentMethod,
                                modeExpedition = selectedModeExpedition,
                                remarque = remarqueInput,
                                promoNote = finalPromoNote,
                                selectedPromoId = selectedPromoId,
                                remisePercent = globalRemisePercent,
                                remiseMontant = globalRemiseMontant,
                                voucherDiscount = voucherDiscount,
                                totalFreeItems = totalFreeItemsCount,
                                totalHt = totalHt,
                                totalDiscount = totalDiscountAmount,
                                totalTva = totalTva,
                                totalTtc = netTotalTtc,
                                hasAnormalPrice = isPriceAnormal
                            )
                            orderViewModel.createOrder(newOrder)

                            // Automatically generate & save PDF safely
                            try {
                                PdfGenerator.generateOrderPdf(context, newOrder)
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }

                            Toast.makeText(context, "Bon de Commande ${newOrder.orderNumber} créé avec succès!", Toast.LENGTH_LONG).show()
                            onOrderCreated()
                        }
                    } else {
                        Toast.makeText(context, "Veuillez sélectionner un client et au moins un produit avec sa quantité.", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .shadow(16.dp, RoundedCornerShape(16.dp), spotColor = BardahlYellow),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BardahlYellow,
                    contentColor = BardahlBlack
                ),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = BardahlBlack,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEditMode) "ENREGISTRER LES MODIFICATIONS" else "VALIDER ET GÉNÉRER LE BON DE COMMANDE",
                        fontWeight = FontWeight.Black,
                        fontSize = 13.5.sp,
                        color = BardahlBlack,
                        textAlign = TextAlign.Center,
                        letterSpacing = 0.3.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Product Browser Dialog
    if (showProductBrowser) {
        var productSearch by remember { mutableStateOf("") }
        val filteredProds = products.filter {
            productSearch.isBlank() ||
            it.name.contains(productSearch, ignoreCase = true) ||
            it.reference.contains(productSearch, ignoreCase = true) ||
            it.code.contains(productSearch, ignoreCase = true) ||
            it.code.startsWith(productSearch, ignoreCase = true)
        }

        AlertDialog(
            onDismissRequest = { showProductBrowser = false },
            containerColor = DarkSurface,
            title = { Text("Sélectionner un Produit Bardahl", color = TextPrimaryDark, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    BardahlTextField(
                        value = productSearch,
                        onValueChange = { productSearch = it },
                        label = "Chercher par nom, Réf ou Code Article...",
                        leadingIcon = Icons.Default.Search
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyColumn(modifier = Modifier.height(280.dp)) {
                        items(filteredProds) { prod ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        productToQuantityPick = prod
                                        showProductBrowser = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prod.name, fontSize = 13.sp, color = TextPrimaryDark, fontWeight = FontWeight.Bold)
                                    Text("Réf: ${prod.reference} | Cond: ${prod.packaging}", fontSize = 11.sp, color = TextSecondaryDark)
                                }
                                Text(String.format("%.2f DH", prod.unitPriceTtc), fontSize = 13.sp, color = BardahlYellow, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = BardahlCardBorder.copy(alpha = 0.4f))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showProductBrowser = false }) {
                    Text("Fermer", color = TextSecondaryDark)
                }
            }
        )
    }

    // Product Quantity & Free Units Pick Dialog
    if (productToQuantityPick != null) {
        val prod = productToQuantityPick!!
        var quantityInput by remember { mutableStateOf("0") }
        var freeQuantityInput by remember { mutableStateOf("0") }
        var discountInput by remember { mutableStateOf("0") }
        var promoTagInput by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { productToQuantityPick = null },
            containerColor = DarkSurface,
            title = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Saisir la Quantité & Gratuité", color = TextPrimaryDark, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(prod.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                    Text("Réf: ${prod.reference} | Prix: ${prod.unitPriceTtc} DH TTC / Unité", fontSize = 11.sp, color = TextSecondaryDark)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Quantité facturée
                    val prodUpb = if (prod.unitsPerBox > 0) prod.unitsPerBox else 12
                    val currentFacture = quantityInput.toIntOrNull() ?: 0
                    val currentCartons = currentFacture / prodUpb

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Quantité Facturée :", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimaryDark)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Cond: ${prodUpb} un./ctn", fontSize = 10.sp, color = TextSecondaryDark)
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(
                                onClick = {
                                    val cur = quantityInput.toIntOrNull() ?: 0
                                    quantityInput = if (cur >= prodUpb) (cur - prodUpb).toString() else "0"
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.RemoveCircleOutline, contentDescription = "-1 Ctn", tint = BardahlYellow, modifier = Modifier.size(16.dp))
                            }
                            Text("$currentCartons Ctn", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
                            IconButton(
                                onClick = {
                                    val cur = quantityInput.toIntOrNull() ?: 0
                                    quantityInput = (cur + prodUpb).toString()
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.AddCircleOutline, contentDescription = "+1 Ctn", tint = BardahlYellow, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(
                            onClick = {
                                val current = quantityInput.toIntOrNull() ?: 0
                                if (current > 0) quantityInput = (current - 1).toString()
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(BardahlYellow)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Moins", tint = BardahlBlack)
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Box(
                            modifier = Modifier
                                .width(95.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkBackground)
                                .border(1.5.dp, BardahlYellow, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicTextField(
                                value = quantityInput,
                                onValueChange = { quantityInput = it.filter { char -> char.isDigit() } },
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                cursorBrush = SolidColor(BardahlYellow),
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (quantityInput.isEmpty()) {
                                            Text("0", color = TextSecondaryDark, fontSize = 22.sp, fontWeight = FontWeight.Black)
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        IconButton(
                            onClick = {
                                val current = quantityInput.toIntOrNull() ?: 0
                                quantityInput = (current + 1).toString()
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(BardahlYellow)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Plus", tint = BardahlBlack)
                        }
                    }

                    // Quantité Gratuite (Offerte)
                    Text("Quantité Offerte / Gratuite (0 DH) :", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(
                            onClick = {
                                val current = freeQuantityInput.toIntOrNull() ?: 0
                                if (current > 0) freeQuantityInput = (current - 1).toString()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(StatusDelivered.copy(alpha = 0.25f))
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Moins", tint = StatusDelivered)
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Box(
                            modifier = Modifier
                                .width(95.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkBackground)
                                .border(1.5.dp, StatusDelivered, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicTextField(
                                value = freeQuantityInput,
                                onValueChange = { freeQuantityInput = it.filter { char -> char.isDigit() } },
                                textStyle = TextStyle(
                                    color = StatusDelivered,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                cursorBrush = SolidColor(StatusDelivered),
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (freeQuantityInput.isEmpty()) {
                                            Text("0", color = TextSecondaryDark, fontSize = 22.sp, fontWeight = FontWeight.Black)
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        IconButton(
                            onClick = {
                                val current = freeQuantityInput.toIntOrNull() ?: 0
                                freeQuantityInput = (current + 1).toString()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(StatusDelivered.copy(alpha = 0.25f))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Plus", tint = StatusDelivered)
                        }
                    }

                    // Quick Promo Presets
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                val q = quantityInput.toIntOrNull() ?: 0
                                if (q == 0) {
                                    quantityInput = "10"
                                    freeQuantityInput = "1"
                                } else {
                                    freeQuantityInput = maxOf(1, q / 10).toString()
                                }
                                promoTagInput = "Promo 10+1"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow.copy(alpha = 0.2f), contentColor = BardahlYellow),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+10+1 Offert", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                val currentQ = quantityInput.toIntOrNull() ?: 0
                                freeQuantityInput = if (currentQ > 0) currentQ.toString() else "1"
                                quantityInput = "0"
                                promoTagInput = "Gratuité 100%"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusDelivered.copy(alpha = 0.2f), contentColor = StatusDelivered),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("100% Gratuit", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // NEW-03: Champ Remise Commerciale (%) avec boutons d'accès rapide
                    Text("Remise Commerciale (%) :", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF007AFF))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("0", "5", "10", "15", "20", "25").forEach { rPct ->
                            val isSel = discountInput == rPct
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isSel) Color(0xFF007AFF) else DarkBackground,
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (isSel) Color(0xFF007AFF) else BardahlCardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { discountInput = rPct }
                            ) {
                                Text(
                                    "$rPct%",
                                    color = if (isSel) Color.White else TextPrimaryDark,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = discountInput,
                        onValueChange = { discountInput = it },
                        label = { Text("Taux Remise Ligne (%)", fontSize = 11.sp, color = TextSecondaryDark) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF007AFF),
                            unfocusedBorderColor = BardahlCardBorder,
                            focusedTextColor = TextPrimaryDark,
                            unfocusedTextColor = TextPrimaryDark
                        )
                    )

                    val qtyInt = quantityInput.toIntOrNull() ?: 0
                    val discPct = discountInput.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
                    val rawTotal = qtyInt * prod.unitPriceTtc
                    val brutTotal = rawTotal * (1.0 - discPct / 100.0)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkBackground)
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Total Ligne TTC: ${String.format(java.util.Locale.US, "%.2f DH", brutTotal)}" +
                                    if (discPct > 0.0) " (-${String.format(java.util.Locale.US, "%.1f", discPct).removeSuffix(".0")}%)" else "",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                color = BardahlYellow
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qty = quantityInput.toIntOrNull() ?: 0
                        val freeQty = freeQuantityInput.toIntOrNull() ?: 0
                        val disc = discountInput.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
                        if (qty > 0 || freeQty > 0) {
                            val existing = selectedItems.find { it.productId == prod.id }
                            selectedItems = if (existing != null) {
                                selectedItems.map {
                                    if (it.productId == prod.id) it.copy(
                                        quantity = it.quantity + qty,
                                        freeQuantity = it.freeQuantity + freeQty,
                                        discountPercentage = if (disc > 0.0) disc else it.discountPercentage,
                                        promoTag = promoTagInput
                                    ) else it
                                }
                            } else {
                                selectedItems + OrderItem(
                                    productId = prod.id,
                                    productName = prod.name,
                                    productReference = prod.reference,
                                    quantity = qty,
                                    freeQuantity = freeQty,
                                    discountPercentage = disc,
                                    promoTag = promoTagInput,
                                    unitPriceTtc = prod.unitPriceTtc,
                                    unitsPerBox = prod.unitsPerBox
                                )
                            }
                            productToQuantityPick = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "AJOUTER AU BON DE COMMANDE",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = BardahlBlack
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { productToQuantityPick = null },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Annuler", color = TextSecondaryDark, fontSize = 13.sp)
                }
            }
        )
    }

    // Saisie directe de Cartons & Unités par clavier (Web-like)
    if (itemToEditIndex != null && itemToEditIndex!! in selectedItems.indices) {
        val itm = selectedItems[itemToEditIndex!!]
        val catMeta = products.find { it.id == itm.productId || it.reference == itm.productReference }
        val upb = (catMeta?.unitsPerBox ?: (if (itm.unitsPerBox > 0) itm.unitsPerBox else 12)).coerceAtLeast(1)

        AlertDialog(
            onDismissRequest = { itemToEditIndex = null },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "Saisie Quantité (Carton / Unité)",
                    color = BardahlYellow,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(itm.productName, fontSize = 12.sp, color = TextPrimaryDark, fontWeight = FontWeight.Bold)
                    Text("Conditionnement: $upb unités par carton", fontSize = 11.sp, color = TextSecondaryDark)

                    OutlinedTextField(
                        value = editCartonsInput,
                        onValueChange = { valNum ->
                            val clean = valNum.filter { it.isDigit() }
                            editCartonsInput = clean
                            val c = clean.toIntOrNull() ?: 0
                            editUnitsInput = (c * upb).toString()
                        },
                        label = { Text("Nombre de Cartons") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BardahlYellow,
                            unfocusedBorderColor = BardahlCardBorder,
                            focusedTextColor = TextPrimaryDark,
                            unfocusedTextColor = TextPrimaryDark
                        )
                    )

                    OutlinedTextField(
                        value = editUnitsInput,
                        onValueChange = { valNum ->
                            val clean = valNum.filter { it.isDigit() }
                            editUnitsInput = clean
                            val u = clean.toIntOrNull() ?: 0
                            editCartonsInput = (u / upb).toString()
                        },
                        label = { Text("Nombre Total d'Unités") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BardahlYellow,
                            unfocusedBorderColor = BardahlCardBorder,
                            focusedTextColor = TextPrimaryDark,
                            unfocusedTextColor = TextPrimaryDark
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newUnits = editUnitsInput.toIntOrNull() ?: ((editCartonsInput.toIntOrNull() ?: 0) * upb)
                        selectedItems = selectedItems.mapIndexed { i, item ->
                            if (i == itemToEditIndex) {
                                val minAllowed = if (item.freeQuantity > 0) 0 else 1
                                item.copy(quantity = newUnits.coerceAtLeast(minAllowed))
                            } else item
                        }
                        itemToEditIndex = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack)
                ) {
                    Text("Valider", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToEditIndex = null }) {
                    Text("Annuler", color = TextSecondaryDark)
                }
            }
        )
    }

    // PRIX-01: Dialog de modification du prix unitaire TTC
    if (itemIndexToEditPrice != null) {
        val targetIdx = itemIndexToEditPrice!!
        val currentTargetItem = selectedItems.getOrNull(targetIdx)

        if (currentTargetItem != null) {
            AlertDialog(
                onDismissRequest = { itemIndexToEditPrice = null },
                containerColor = DarkSurface,
                title = {
                    Text(
                        text = "Modifier le Prix Unitaire TTC (PRIX-01)",
                        color = BardahlYellow,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${currentTargetItem.productName} (Réf: ${currentTargetItem.productReference})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimaryDark
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Règle métier confirmée : Le commercial est autorisé à modifier le prix unitaire directement. Le montant de la ligne et les promotions sur montant seront recalculés automatiquement sans changer les quantités.",
                            fontSize = 11.sp,
                            color = TextSecondaryDark
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = tempPriceInput,
                            onValueChange = { tempPriceInput = it },
                            label = { Text("Nouveau Prix Unitaire TTC (DH)", color = TextSecondaryDark) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BardahlYellow,
                                unfocusedBorderColor = BardahlCardBorder,
                                focusedTextColor = TextPrimaryDark,
                                unfocusedTextColor = TextPrimaryDark
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val parsed = tempPriceInput.replace(',', '.').toDoubleOrNull()
                            if (parsed != null && parsed >= 0.0) {
                                val catProd = products.find { it.id == currentTargetItem.productId || it.reference == currentTargetItem.productReference }
                                val origPrice = catProd?.unitPriceTtc ?: currentTargetItem.unitPriceTtc
                                val modified = Math.abs(parsed - origPrice) > 0.05
                                selectedItems = selectedItems.mapIndexed { i, itm ->
                                    if (i == targetIdx) itm.copy(unitPriceTtc = parsed, isPriceModified = modified) else itm
                                }
                            }
                            itemIndexToEditPrice = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack)
                    ) {
                        Text("Valider", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { itemIndexToEditPrice = null }) {
                        Text("Annuler", color = TextSecondaryDark)
                    }
                }
            )
        }

        // NEW-01: Dialog de saisie manuelle libre de la remise commerciale (%) par article en commande
        if (itemIndexToEditRemise != null) {
            val targetIdx = itemIndexToEditRemise!!
            val currentTargetItem = selectedItems.getOrNull(targetIdx)
            if (currentTargetItem != null) {
                var tempRemiseInput by remember(targetIdx) {
                    mutableStateOf(if (currentTargetItem.discountPercentage > 0.0) String.format(java.util.Locale.US, "%.1f", currentTargetItem.discountPercentage).removeSuffix(".0") else "0")
                }
                AlertDialog(
                    onDismissRequest = { itemIndexToEditRemise = null },
                    containerColor = DarkSurface,
                    title = {
                        Text(
                            "Remise Commerciale (%)",
                            color = BardahlYellow,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    },
                    text = {
                        Column {
                            Text(
                                "${currentTargetItem.productReference} - ${currentTargetItem.productName}",
                                color = TextPrimaryDark,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                "Sélectionnez un palier ou saisissez librement le pourcentage de remise souhaité :",
                                color = TextSecondaryDark,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            // Paliers rapides
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("0", "5", "10", "15", "20", "25", "30").forEach { pVal ->
                                    val isSel = tempRemiseInput == pVal
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) BardahlYellow else DarkBackground,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, if (isSel) BardahlYellow else BardahlCardBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { tempRemiseInput = pVal }
                                    ) {
                                        Text(
                                            "$pVal%",
                                            color = if (isSel) BardahlBlack else TextPrimaryDark,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            OutlinedTextField(
                                value = tempRemiseInput,
                                onValueChange = { tempRemiseInput = it },
                                label = { Text("Taux de remise (%)") },
                                trailingIcon = { Text("%", color = BardahlYellow, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = BardahlYellow,
                                    unfocusedBorderColor = BardahlCardBorder,
                                    focusedTextColor = TextPrimaryDark,
                                    unfocusedTextColor = TextPrimaryDark
                                )
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val parsed = tempRemiseInput.replace(',', '.').toDoubleOrNull()
                                if (parsed != null && parsed >= 0.0) {
                                    val safeRemise = parsed.coerceIn(0.0, 100.0)
                                    selectedItems = selectedItems.mapIndexed { i, itm ->
                                        if (i == targetIdx) itm.copy(discountPercentage = safeRemise) else itm
                                    }
                                }
                                itemIndexToEditRemise = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack)
                        ) {
                            Text("Appliquer", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { itemIndexToEditRemise = null }) {
                            Text("Annuler", color = TextSecondaryDark)
                        }
                    }
                )
            }
        }
    }
}
