package com.bardahl.maroc.ui.screens.devis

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bardahl.maroc.domain.model.*
import com.bardahl.maroc.util.PdfGenerator
import com.bardahl.maroc.ui.theme.*
import com.bardahl.maroc.ui.viewmodels.*
import com.bardahl.maroc.ui.components.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun DevisScreen(
    orderViewModel: OrderViewModel,
    clientViewModel: ClientViewModel,
    productViewModel: ProductViewModel,
    authViewModel: AuthViewModel,
    onSettingsClick: () -> Unit = {},
    onNavigateToOrders: () -> Unit = {}
) {
    val devisList by orderViewModel.devis.collectAsState()
    val allClients by clientViewModel.clientsList.collectAsState()
    val authState by authViewModel.authState.collectAsState()
    val currentUser = (authState as? AuthState.Success)?.user
    val isAdmin = currentUser?.role == UserRole.ADMIN
    val context = LocalContext.current

    val enrichDevisForPdf: (Devis) -> Devis = { d ->
        val cli = allClients.find { it.id == d.clientId || it.companyName.equals(d.clientName, ignoreCase = true) }
        if (cli != null) {
            d.copy(
                clientCity = d.clientCity.ifBlank { cli.city },
                clientIce = d.clientIce.ifBlank { cli.ice }
            )
        } else d
    }

    // Scoped visibility: Commercial sees only their own quotes, Admin sees all
    val userCommId = currentUser?.id ?: ""
    val userCommName = currentUser?.firstName ?: ""
    val userEmail = currentUser?.email ?: ""
    val visibleDevis = if (isAdmin) {
        devisList
    } else {
        devisList.filter { d ->
            d.commercialId == userCommId ||
            (userCommName.isNotBlank() && d.commercialName.contains(userCommName, ignoreCase = true)) ||
            (userEmail.isNotBlank() && d.commercialEmail.equals(userEmail, ignoreCase = true))
        }
    }

    LaunchedEffect(Unit) {
        orderViewModel.refreshDevisFromSupabase()
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedStatusFilter by remember { mutableStateOf("TOUS") }
    val statusFilters = listOf("TOUS", "EN ATTENTE", "VALIDÉ", "CONVERTI", "EXPIRÉ")

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingDevis by remember { mutableStateOf<Devis?>(null) }
    var deletingDevis by remember { mutableStateOf<Devis?>(null) }
    var selectedDevisForDetails by remember { mutableStateOf<Devis?>(null) }

    val filteredDevis = visibleDevis.filter { d ->
        val q = searchQuery.trim().lowercase()
        val matchesSearch = q.isBlank() ||
                d.devisNumber.lowercase().contains(q) ||
                d.clientName.lowercase().contains(q) ||
                d.commercialName.lowercase().contains(q) ||
                d.clientCity.lowercase().contains(q) ||
                d.clientIce.lowercase().contains(q)

        val matchesStatus = when (selectedStatusFilter) {
            "TOUS" -> true
            "EN ATTENTE" -> d.status == DevisStatus.EN_ATTENTE
            "VALIDÉ" -> d.status == DevisStatus.VALIDE
            "CONVERTI" -> d.status == DevisStatus.CONVERTI
            "EXPIRÉ" -> d.status == DevisStatus.EXPIRE
            else -> true
        }

        matchesSearch && matchesStatus
    }

    // KPIs
    val totalDevisCount = visibleDevis.size
    val totalCaDevise = visibleDevis.sumOf { it.totalTtc }
    val pendingCount = visibleDevis.count { it.status == DevisStatus.EN_ATTENTE }
    val convertedCount = visibleDevis.count { it.status == DevisStatus.CONVERTI }

    Scaffold(
        topBar = {
            BardahlHeader(
                title = "Devis & Estimations",
                subtitle = if (isAdmin) "Direction Bardahl • Duplicatas" else "Commercial • Offres de Prix",
                onSettingsClick = onSettingsClick,
                actions = {
                    IconButton(
                        onClick = {
                            orderViewModel.refreshDevisFromSupabase()
                            Toast.makeText(context, "Devis actualisés avec succès", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualiser", tint = BardahlYellow)
                    }

                    Surface(
                        color = BardahlYellow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showCreateDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = BardahlBlack, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Nouveau", color = BardahlBlack, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = BardahlYellow,
                contentColor = BardahlBlack,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                icon = {
                    Icon(Icons.Default.Add, contentDescription = null, tint = BardahlBlack, modifier = Modifier.size(20.dp))
                },
                text = {
                    Text("Nouveau Devis", fontWeight = FontWeight.Black, fontSize = 13.sp, color = BardahlBlack)
                }
            )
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
                label = "Rechercher numéro, client, ville...",
                leadingIcon = Icons.Default.Search
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Status Filter Chips Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                statusFilters.forEach { filter ->
                    val isSelected = selectedStatusFilter == filter
                    val count = when (filter) {
                        "TOUS" -> visibleDevis.size
                        "EN ATTENTE" -> visibleDevis.count { it.status == DevisStatus.EN_ATTENTE }
                        "VALIDÉ" -> visibleDevis.count { it.status == DevisStatus.VALIDE }
                        "CONVERTI" -> visibleDevis.count { it.status == DevisStatus.CONVERTI }
                        "EXPIRÉ" -> visibleDevis.count { it.status == DevisStatus.EXPIRE }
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
                            .clickable { selectedStatusFilter = filter }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = filter,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                            color = chipTextColor
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) BardahlBlack.copy(alpha = 0.2f) else BardahlCardBorder)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "$count",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) BardahlBlack else TextSecondaryDark
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // KPI Cards Horizontal Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DevisKpiCard("Total Devis", "$totalDevisCount", Icons.Default.Description, BardahlYellow)
                DevisKpiCard("Montant TTC", String.format("%.0f DH", totalCaDevise), Icons.Default.MonetizationOn, StatusDelivered)
                DevisKpiCard("En Attente", "$pendingCount", Icons.Default.HourglassTop, Color(0xFFFF9500))
                DevisKpiCard("Convertis", "$convertedCount", Icons.Default.CheckCircle, StatusDelivered)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Content List or Empty State
            if (filteredDevis.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = null,
                            tint = TextSecondaryDark.copy(alpha = 0.4f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Aucun devis trouvé",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimaryDark
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Appuyez sur \"Nouveau Devis\" pour créer une offre de prix commerciale.",
                            fontSize = 12.sp,
                            color = TextSecondaryDark,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = { showCreateDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = BardahlBlack, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Nouveau Devis", color = BardahlBlack, fontWeight = FontWeight.Black, fontSize = 13.sp)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    itemsIndexed(filteredDevis, key = { idx, d -> "${d.id}_$idx" }) { _, devis ->
                        DevisCard(
                            devis = enrichDevisForPdf(devis),
                            onPdfClick = {
                                PdfGenerator.generateDevisPdf(context, enrichDevisForPdf(devis))
                                Toast.makeText(context, "Téléchargement Devis PDF en cours...", Toast.LENGTH_SHORT).show()
                            },
                            onClick = {
                                selectedDevisForDetails = devis
                            },
                            onConvertClick = {
                                val createdOrder = orderViewModel.convertDevisToOrder(devis)
                                Toast.makeText(
                                    context,
                                    "Devis ${devis.devisNumber} converti avec succès en bon N° ${createdOrder.orderNumber} !",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onNavigateToOrders = onNavigateToOrders
                        )
                    }
                }
            }
        }
    }

    // Devis Detail Dialog with Company Info Header
    selectedDevisForDetails?.let { devis ->
        Dialog(onDismissRequest = { selectedDevisForDetails = null }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(16.dp),
                color = BardahlCardDark,
                border = androidx.compose.foundation.BorderStroke(1.dp, BardahlCardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // Title Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DEVIS : ${devis.devisNumber}",
                            fontWeight = FontWeight.Black,
                            fontSize = 17.sp,
                            color = BardahlYellow
                        )
                        IconButton(onClick = { selectedDevisForDetails = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondaryDark)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 1. Official Company Legal Header Box
                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BardahlYellow.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(CompanyInfo.FULL_NAME, fontWeight = FontWeight.Black, fontSize = 14.sp, color = Color.White)
                            Text(CompanyInfo.CAPITAL, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BardahlYellow)
                            Text(CompanyInfo.ADDRESS, fontSize = 10.sp, color = TextSecondaryDark)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("ICE: ${CompanyInfo.ICE} • RC: ${CompanyInfo.RC} • TP: ${CompanyInfo.TP}", fontSize = 9.5.sp, color = TextSecondaryDark)
                            Text("C.N.S.S.: ${CompanyInfo.CNSS} • I.F.: ${CompanyInfo.IF}", fontSize = 9.5.sp, color = TextSecondaryDark)
                            Text("Tél: ${CompanyInfo.PHONES}", fontSize = 9.5.sp, color = TextSecondaryDark)
                            Text("Email: ${CompanyInfo.EMAIL} • ${CompanyInfo.WEBSITE}", fontSize = 9.5.sp, color = BardahlYellow)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 2. Client & Terms
                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BardahlCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("INFORMATIONS CLIENT", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BardahlYellow)
                            Text(devis.clientName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
                            if (devis.clientCity.isNotBlank()) Text("Ville: ${devis.clientCity}", fontSize = 11.sp, color = TextSecondaryDark)
                            if (devis.clientIce.isNotBlank()) Text("ICE: ${devis.clientIce}", fontSize = 11.sp, color = TextSecondaryDark)
                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(color = BardahlCardBorder)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("MODALITÉS", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BardahlYellow)
                            Text("Date: ${devis.date}", fontSize = 11.sp, color = TextSecondaryDark)
                            Text("Paiement: ${devis.paymentMethod}", fontSize = 11.sp, color = TextSecondaryDark)
                            Text("Expédition: ${devis.modeExpedition}", fontSize = 11.sp, color = TextSecondaryDark)
                            Text("Commercial: ${devis.commercialName.ifBlank { "Direction Bardahl" }}", fontSize = 11.sp, color = TextSecondaryDark)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 3. Articles Table (including distinct gifts & free units)
                    Text("ARTICLES DU DEVIS (${devis.items.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimaryDark)
                    Spacer(modifier = Modifier.height(6.dp))
                    devis.items.forEach { item ->
                        val isGiftOnly = (item.quantity == 0 || item.unitPriceTtc == 0.0 || item.promoTag.contains("Offert", ignoreCase = true) || item.promoTag.contains("Cadeau", ignoreCase = true)) && item.freeQuantity > 0
                        Surface(
                            color = if (isGiftOnly) Color(0xFF132A1C) else DarkSurface,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                if (isGiftOnly) 1.dp else 0.5.dp,
                                if (isGiftOnly) StatusDelivered.copy(alpha = 0.55f) else BardahlCardBorder
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isGiftOnly) "🎁 [${item.productReference}] ${item.productName}" else "[${item.productReference}] ${item.productName}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isGiftOnly) StatusDelivered else Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isGiftOnly) {
                                        Text(
                                            text = "+${item.freeQuantity} un. gratuit(s) (${item.promoTag.ifBlank { "Cadeau Offert" }})",
                                            fontSize = 10.sp,
                                            color = StatusDelivered,
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        val freePart = if (item.freeQuantity > 0) " • +${item.freeQuantity} Offert" else ""
                                        val discPart = if (item.discountPercentage > 0) " • -${item.discountPercentage.toInt()}%" else ""
                                        Text(
                                            text = "${item.quantity} un. x ${String.format("%.2f", item.unitPriceTtc)} DH$discPart$freePart",
                                            fontSize = 10.sp,
                                            color = if (item.freeQuantity > 0) StatusDelivered else TextSecondaryDark
                                        )
                                    }
                                }
                                Text(
                                    text = if (isGiftOnly) "0.00 DH" else String.format("%.2f DH", item.totalTtc),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isGiftOnly) StatusDelivered else BardahlYellow
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 4. Financial Totals Card
                    val totalFreeInDevis = maxOf(devis.totalFreeItems, devis.items.sumOf { it.freeQuantity })
                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BardahlYellow.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total H.T :", fontSize = 11.sp, color = TextSecondaryDark)
                                Text(String.format("%.2f DH", devis.totalHt), fontSize = 11.sp, color = Color.White)
                            }
                            if (totalFreeInDevis > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Articles Offerts :", fontSize = 11.sp, color = StatusDelivered)
                                    Text("+$totalFreeInDevis U (0.00 DH)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                }
                            }
                            if (devis.totalDiscount > 0) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Remise Accordée :", fontSize = 11.sp, color = StatusCancelled)
                                    Text(String.format("-%.2f DH", devis.totalDiscount), fontSize = 11.sp, color = StatusCancelled)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("T.V.A (20%) :", fontSize = 11.sp, color = TextSecondaryDark)
                                Text(String.format("%.2f DH", devis.totalTva), fontSize = 11.sp, color = Color.White)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(color = BardahlYellow.copy(alpha = 0.4f))
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("TOTAL NET TTC :", fontSize = 13.sp, fontWeight = FontWeight.Black, color = BardahlYellow)
                                Text(String.format("%.2f DH", devis.totalTtc), fontSize = 14.sp, fontWeight = FontWeight.Black, color = BardahlYellow)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // 5. Action Buttons (PDF, Convertir, Modifier & Supprimer selon droits)
                    val isOwner = devis.commercialId == userCommId ||
                        (userCommName.isNotBlank() && devis.commercialName.contains(userCommName, ignoreCase = true)) ||
                        (userEmail.isNotBlank() && devis.commercialEmail.equals(userEmail, ignoreCase = true))
                    val canEditOrDelete = (isAdmin || isOwner) && devis.status != DevisStatus.CONVERTI

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                PdfGenerator.generateDevisPdf(context, enrichDevisForPdf(devis))
                                Toast.makeText(context, "Téléchargement Devis PDF en cours...", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = BardahlBlack, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Télécharger PDF", color = BardahlBlack, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        if (devis.status != DevisStatus.CONVERTI) {
                            Button(
                                onClick = {
                                    selectedDevisForDetails = null
                                    val createdOrder = orderViewModel.convertDevisToOrder(devis)
                                    Toast.makeText(
                                        context,
                                        "Devis ${devis.devisNumber} converti avec succès en bon N° ${createdOrder.orderNumber} !",
                                        Toast.LENGTH_LONG
                                    ).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = StatusDelivered),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Transform, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Convertir", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    if (canEditOrDelete) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    selectedDevisForDetails = null
                                    editingDevis = devis
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = BardahlYellow.copy(alpha = 0.12f),
                                    contentColor = BardahlYellow
                                ),
                                border = androidx.compose.foundation.BorderStroke(1.dp, BardahlYellow.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = BardahlYellow, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Modifier", color = BardahlYellow, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    deletingDevis = devis
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = StatusCancelled.copy(alpha = 0.12f),
                                    contentColor = StatusCancelled
                                ),
                                border = androidx.compose.foundation.BorderStroke(1.dp, StatusCancelled.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = StatusCancelled, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Supprimer", color = StatusCancelled, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Delete Devis Confirmation Dialog (MOB-01)
    deletingDevis?.let { targetDevis ->
        AlertDialog(
            onDismissRequest = { deletingDevis = null },
            containerColor = DarkSurface,
            title = { Text("Supprimer ce devis ?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Voulez-vous vraiment supprimer le devis N° ${targetDevis.devisNumber} pour ${targetDevis.clientName} ?",
                    color = TextSecondaryDark
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        orderViewModel.deleteDevis(targetDevis.id)
                        deletingDevis = null
                        selectedDevisForDetails = null
                        Toast.makeText(context, "Devis ${targetDevis.devisNumber} supprimé.", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusCancelled)
                ) {
                    Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDevis = null }) {
                    Text("Annuler", color = Color.White)
                }
            }
        )
    }

    // Create Devis Dialog
    if (showCreateDialog) {
        CreateDevisDialog(
            clientViewModel = clientViewModel,
            productViewModel = productViewModel,
            orderViewModel = orderViewModel,
            authViewModel = authViewModel,
            existingDevis = devisList,
            initialDevis = null,
            onDismiss = { showCreateDialog = false },
            onDevisCreated = { newDevis ->
                orderViewModel.createDevis(newDevis)
                showCreateDialog = false
                Toast.makeText(context, "Devis ${newDevis.devisNumber} créé avec succès !", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Edit Devis Dialog (MOB-01)
    editingDevis?.let { devToEdit ->
        CreateDevisDialog(
            clientViewModel = clientViewModel,
            productViewModel = productViewModel,
            orderViewModel = orderViewModel,
            authViewModel = authViewModel,
            existingDevis = devisList,
            initialDevis = devToEdit,
            onDismiss = { editingDevis = null },
            onDevisCreated = { updatedDevis ->
                orderViewModel.updateDevis(updatedDevis)
                editingDevis = null
                Toast.makeText(context, "Devis ${updatedDevis.devisNumber} mis à jour !", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
fun DevisKpiCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    Surface(
        color = BardahlCardDark,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, BardahlCardBorder),
        modifier = Modifier.width(135.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = title, fontSize = 10.sp, color = TextSecondaryDark, fontWeight = FontWeight.SemiBold)
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = TextPrimaryDark)
        }
    }
}

@Composable
fun DevisCard(
    devis: Devis,
    onPdfClick: () -> Unit,
    onClick: () -> Unit,
    onConvertClick: () -> Unit,
    onNavigateToOrders: () -> Unit
) {
    val statusColor = when (devis.status) {
        DevisStatus.EN_ATTENTE -> Color(0xFFFF9500)
        DevisStatus.VALIDE -> StatusValidated
        DevisStatus.CONVERTI -> StatusDelivered
        DevisStatus.EXPIRE -> StatusCancelled
    }

    Surface(
        color = BardahlCardDark,
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, BardahlCardBorder),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header: Devis Number & Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = BardahlYellow, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = devis.devisNumber,
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        color = TextPrimaryDark
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = onPdfClick,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.PictureAsPdf,
                            contentDescription = "PDF",
                            tint = BardahlYellow,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusColor.copy(alpha = 0.15f))
                            .border(1.dp, statusColor.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = devis.status.label,
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Client & Info
            Text(
                text = devis.clientName,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = TextPrimaryDark
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (devis.clientCity.isNotBlank()) {
                    Text(text = "📍 ${devis.clientCity}", fontSize = 11.sp, color = TextSecondaryDark)
                }
                if (devis.clientIce.isNotBlank()) {
                    Text(text = "ICE: ${devis.clientIce}", fontSize = 11.sp, color = TextSecondaryDark)
                }
                Text(text = "📅 ${devis.date}", fontSize = 11.sp, color = TextSecondaryDark)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Totals
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkSurface, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(text = "Total HT", fontSize = 10.sp, color = TextSecondaryDark)
                    Text(text = String.format("%.2f DH", devis.totalHt), fontSize = 12.sp, color = TextPrimaryDark)
                }
                Column {
                    Text(text = "Articles", fontSize = 10.sp, color = TextSecondaryDark)
                    Text(text = "${devis.items.size} réf.", fontSize = 12.sp, color = TextPrimaryDark)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = "Total TTC", fontSize = 10.sp, color = TextSecondaryDark)
                    Text(
                        text = String.format("%.2f DH", devis.totalTtc),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = BardahlYellow
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Actions: Convert to Order or View Linked Order
            if (devis.status == DevisStatus.CONVERTI) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StatusDelivered.copy(alpha = 0.12f))
                        .border(1.dp, StatusDelivered.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                        .clickable { onNavigateToOrders() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusDelivered, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Converti → ${devis.convertedOrderNumber ?: "Bon de Commande"}",
                            color = StatusDelivered,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(text = "Voir le bon →", color = StatusDelivered, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onConvertClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = StatusDelivered),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Transform, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Convertir en Bon de Commande",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun CreateDevisDialog(
    clientViewModel: ClientViewModel,
    productViewModel: ProductViewModel,
    orderViewModel: OrderViewModel,
    authViewModel: AuthViewModel,
    existingDevis: List<Devis> = emptyList(),
    initialDevis: Devis? = null,
    onDismiss: () -> Unit,
    onDevisCreated: (Devis) -> Unit
) {
    val context = LocalContext.current
    val isEditMode = initialDevis != null
    val clients by clientViewModel.clientsList.collectAsState()
    val products by productViewModel.products.collectAsState()
    val authState by authViewModel.authState.collectAsState()
    val currentUser = (authState as? AuthState.Success)?.user

    val promotions by orderViewModel.promotions.collectAsState()
    var selectedPromoId by remember(initialDevis) {
        mutableStateOf(initialDevis?.selectedPromoId?.ifBlank { "AUTO" } ?: "AUTO")
    }

    val suggestedDevisNumber = remember(existingDevis, initialDevis) {
        initialDevis?.devisNumber ?: com.bardahl.maroc.util.NumberGenerator.getNextDevisNumber(existingDevis)
    }

    // DEV-01: Aucun client présélectionné par défaut lors de la création d'un nouveau devis
    val initialClientMatch = remember(initialDevis, clients) {
        if (initialDevis != null) {
            clients.find { it.id == initialDevis.clientId || it.companyName.equals(initialDevis.clientName, ignoreCase = true) }
        } else null
    }
    var selectedClient by remember(initialDevis) { mutableStateOf<Client?>(initialClientMatch) }
    LaunchedEffect(initialClientMatch) {
        if (initialDevis != null && selectedClient == null && initialClientMatch != null) {
            selectedClient = initialClientMatch
        }
    }
    var clientSearch by remember { mutableStateOf("") }
    var showClientPicker by remember { mutableStateOf(false) }
    var clientError by remember { mutableStateOf(false) }

    var paymentMethod by remember(initialDevis) { mutableStateOf(initialDevis?.paymentMethod ?: "Chèque") }
    val paymentOptions = listOf("Chèque", "Traite 60J", "Traite 90J", "Virement bancaire", "Espèces")

    var modeExpedition by remember(initialDevis) { mutableStateOf(initialDevis?.modeExpedition ?: "Transport Bardahl") }
    val modeOptions = listOf(
        "Transport Bardahl" to "🚚 Transport Bardahl (Livraison directe)",
        "Messagerie CTM / Ghazala" to "📦 Messagerie CTM / Ghazala",
        "Comptoir / Enlèvement" to "🏬 Comptoir / Enlèvement sur place"
    )

    var remarque by remember(initialDevis) { mutableStateOf(initialDevis?.remarque ?: "") }
    val initialPurchasedItems = remember(initialDevis, products) {
        val preserveAll = initialDevis?.selectedPromoId == "NONE"
        (initialDevis?.items ?: emptyList()).filter { item ->
            if (preserveAll) true
            else {
                val isGiftOnly = (item.quantity == 0 || item.unitPriceTtc == 0.0 || item.promoTag.contains("Offert", ignoreCase = true) || item.promoTag.contains("Cadeau", ignoreCase = true)) && item.freeQuantity > 0
                !isGiftOnly
            }
        }.map { item ->
            val catProd = products.find { it.id == item.productId || it.reference == item.productReference }
            val resolvedUpb = catProd?.unitsPerBox ?: item.unitsPerBox.coerceAtLeast(1)
            val baseUnitPrice = if (!item.isPriceModified && catProd != null && catProd.unitPriceTtc > 0.0) catProd.unitPriceTtc else item.unitPriceTtc
            item.copy(unitPriceTtc = baseUnitPrice, unitsPerBox = resolvedUpb, initialQuantity = item.quantity, initialFreeQuantity = item.freeQuantity)
        }
    }
    var selectedProductsList by remember(initialDevis) { mutableStateOf(initialPurchasedItems) }

    var productSearch by remember { mutableStateOf("") }
    var itemToEditIndex by remember { mutableStateOf<Int?>(null) }
    var editCartonsInput by remember { mutableStateOf("") }
    var editUnitsInput by remember { mutableStateOf("") }

    // PRIX-01 & Promotion Conflict state
    var itemIndexToEditPrice by remember { mutableStateOf<Int?>(null) }
    var tempPriceInput by remember { mutableStateOf("") }
    // NEW-01: Remise commerciale manuelle par ligne
    var itemIndexToEditRemise by remember { mutableStateOf<Int?>(null) }
    var tempRemiseInput by remember { mutableStateOf("") }
    var commercialPromoChoices by remember { mutableStateOf(mapOf<String, String>()) }
    // PROMO-ALL-02: Sélecteur manuel de produit filtré par famille
    var familyPromoSelectedProduct by remember { mutableStateOf<Product?>(null) }
    var familyPromoDropdownExpanded by remember { mutableStateOf(false) }
    var familyPromoCartonsInput by remember { mutableStateOf("1") }

    val filteredProducts = products.distinctBy {
        it.reference.trim().uppercase().ifEmpty { it.code.trim().uppercase() }.ifEmpty { it.id }
    }.filter {
        productSearch.isBlank() ||
                it.name.contains(productSearch, ignoreCase = true) ||
                it.reference.contains(productSearch, ignoreCase = true) ||
                it.code.contains(productSearch, ignoreCase = true)
    }

    val filteredClients = clients.filter {
        clientSearch.isBlank() ||
                it.companyName.contains(clientSearch, ignoreCase = true) ||
                it.city.contains(clientSearch, ignoreCase = true) ||
                it.ice.contains(clientSearch, ignoreCase = true)
    }

    val promoAnalysis = remember(selectedProductsList, products, promotions, selectedPromoId, commercialPromoChoices) {
        if (selectedPromoId == "NONE") {
            com.bardahl.maroc.util.PromotionResult()
        } else {
            com.bardahl.maroc.util.PromotionEngine.evaluatePromotions(
                items = selectedProductsList,
                allProducts = products,
                promotions = promotions,
                selectedChoices = commercialPromoChoices,
                selectedPromoId = selectedPromoId
            )
        }
    }

    val totalLineDiscountAmount = selectedProductsList.mapIndexed { idx, itm ->
        val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
        val effectiveUnitPrice = if (promoUnitPrice != null && !itm.isPriceModified) promoUnitPrice else itm.unitPriceTtc
        val promoDiscount = promoAnalysis.lineDiscounts[idx] ?: 0.0
        val finalPct = if (itm.discountPercentage > 0.0) itm.discountPercentage else promoDiscount
        (effectiveUnitPrice * itm.quantity) * (finalPct / 100.0)
    }.sum()

    val voucherDiscount = promoAnalysis.voucherDiscount
    val grossTotalTtc = selectedProductsList.mapIndexed { idx, itm ->
        val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
        val effectiveUnitPrice = if (promoUnitPrice != null && !itm.isPriceModified) promoUnitPrice else itm.unitPriceTtc
        effectiveUnitPrice * itm.quantity
    }.sum()
    val totalTtc = (grossTotalTtc - totalLineDiscountAmount - voucherDiscount).coerceAtLeast(0.0)
    val totalHt = totalTtc / 1.20
    val totalTva = totalTtc - totalHt

    // PROMO-ALL-02 : appartenance à la famille par code famille exact (identique Web)
    val isProductInPromoFamily: (Product, Promotion) -> Boolean = { prod, promo ->
        com.bardahl.maroc.util.PromotionEngine.productBelongsToPromoFamily(prod, promo)
    }

    val applyPromotionToDevis: (Promotion) -> Unit = { promo ->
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

        if (targetProduct != null) {
            val upb = if (targetProduct.unitsPerBox > 0) targetProduct.unitsPerBox else 12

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
                val price = targetProduct.unitPriceTtc
                val targetFam = com.bardahl.maroc.util.PromotionEngine.normalizeFamily(promo.targetFamily)
                val currentFamAmt = selectedProductsList.sumOf { item ->
                    val meta = products.find { it.id == item.productId || it.reference == item.productReference }
                    if (com.bardahl.maroc.util.PromotionEngine.normalizeFamily(meta?.categoryId) == targetFam) {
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

            val freeCartons = if (promo.type == PromotionType.TYPE_2) {
                if (promo.tiers.isNotEmpty()) promo.tiers.first().freeQuantity else promo.freeQuantity.coerceAtLeast(1)
            } else 0
            val freeUnits = freeCartons * upb

            val discountPct = if (promo.tiers.isNotEmpty()) {
                promo.tiers.first().discountPercent
            } else {
                promo.discountPercent
            }

            val existingIdx = selectedProductsList.indexOfFirst { it.productId == targetProduct.id || it.productReference == targetProduct.reference }
            if (existingIdx >= 0) {
                selectedProductsList = selectedProductsList.mapIndexed { idx, itm ->
                    if (idx == existingIdx) {
                        val newQty = if (promo.type == PromotionType.TYPE_4) itm.quantity + requiredUnits else maxOf(itm.quantity, requiredUnits)
                        val newFree = if (promo.type == PromotionType.TYPE_2 && promo.freeItemType == FreeItemType.SAME_PRODUCT) maxOf(itm.freeQuantity, freeUnits) else itm.freeQuantity
                        val newDisc = if (discountPct > 0.0) discountPct else itm.discountPercentage
                        itm.copy(quantity = newQty, freeQuantity = newFree, discountPercentage = newDisc, unitsPerBox = upb, promoTag = promo.name)
                    } else itm
                }
            } else {
                val newItem = OrderItem(
                    productId = targetProduct.id,
                    productName = targetProduct.name,
                    productReference = targetProduct.reference,
                    quantity = requiredUnits,
                    freeQuantity = if (promo.type == PromotionType.TYPE_2 && promo.freeItemType == FreeItemType.SAME_PRODUCT) freeUnits else 0,
                    discountPercentage = discountPct,
                    unitPriceTtc = targetProduct.unitPriceTtc,
                    unitsPerBox = upb,
                    promoTag = promo.name
                )
                selectedProductsList = selectedProductsList + newItem
            }
        }
        }
    }

    // Saisie directe de Cartons & Unités par clavier
    if (itemToEditIndex != null && itemToEditIndex!! in selectedProductsList.indices) {
        val itm = selectedProductsList[itemToEditIndex!!]
        val upb = if (itm.unitsPerBox > 0) itm.unitsPerBox else 12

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
                        val finalUnits = editUnitsInput.toIntOrNull() ?: ((editCartonsInput.toIntOrNull() ?: 1) * upb)
                        if (finalUnits > 0) {
                            selectedProductsList = selectedProductsList.mapIndexed { i, old ->
                                if (i == itemToEditIndex) old.copy(quantity = finalUnits) else old
                            }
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

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = BardahlCardDark,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BardahlYellow.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = BardahlYellow, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isEditMode) "Modifier Devis • $suggestedDevisNumber" else "Nouveau Devis • $suggestedDevisNumber",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = BardahlYellow
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondaryDark)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    // 1. Client Bénéficiaire * (DEV-01: Sélection explicite obligatoire)
                    Text("Client Bénéficiaire * (Obligatoire)", fontSize = 12.sp, color = if (clientError && selectedClient == null) StatusCancelled else TextPrimaryDark, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))

                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            when {
                                clientError && selectedClient == null -> StatusCancelled
                                showClientPicker -> BardahlYellow
                                selectedClient == null -> Color(0xFFFF9500).copy(alpha = 0.7f)
                                else -> BardahlCardBorder
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showClientPicker = !showClientPicker }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedClient?.companyName ?: "Rechercher et sélectionner un client...",
                                        color = if (selectedClient != null) Color.White else Color(0xFFFF9500),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (selectedClient != null) {
                                        Text(
                                            text = "${selectedClient?.city ?: "Maroc"} • ICE: ${selectedClient?.ice ?: "-"}",
                                            color = TextSecondaryDark,
                                            fontSize = 11.sp
                                        )
                                    } else {
                                        Text(
                                            text = "Aucun client sélectionné — appuyez ici pour choisir",
                                            color = if (clientError) StatusCancelled else TextSecondaryDark,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (showClientPicker) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = BardahlYellow
                                )
                            }

                            // Searchable client picker list
                            if (showClientPicker) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BardahlCardDark)
                                        .border(1.dp, BardahlCardBorder, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    BasicTextField(
                                        value = clientSearch,
                                        onValueChange = { clientSearch = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                        cursorBrush = SolidColor(BardahlYellow),
                                        modifier = Modifier.fillMaxWidth(),
                                        decorationBox = { innerTextField ->
                                            if (clientSearch.isEmpty()) {
                                                Text("Chercher par nom, ville, ICE...", color = TextSecondaryDark, fontSize = 12.sp)
                                            }
                                            innerTextField()
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    filteredClients.take(30).forEach { c ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedClient = c
                                                    clientError = false
                                                    showClientPicker = false
                                                }
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(text = c.companyName, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                                Text(text = "${c.city} • ICE: ${c.ice}", fontSize = 10.sp, color = TextSecondaryDark)
                                            }
                                            if (selectedClient?.id == c.id) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = BardahlYellow, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (clientError && selectedClient == null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "⚠️ Client manquant : veuillez rechercher et sélectionner un client avant d'enregistrer.",
                            color = StatusCancelled,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 2. Mode d'Expédition (Spacieux, bien visible et aéré)
                    Text("Mode d'Expédition", fontSize = 12.sp, color = TextPrimaryDark, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        modeOptions.forEach { (modeKey, modeLabel) ->
                            val isSelected = modeExpedition == modeKey
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) BardahlYellow.copy(alpha = 0.15f) else DarkSurface)
                                    .border(1.dp, if (isSelected) BardahlYellow else BardahlCardBorder, RoundedCornerShape(8.dp))
                                    .clickable { modeExpedition = modeKey }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = modeLabel,
                                    fontSize = 12.sp,
                                    color = if (isSelected) BardahlYellow else TextPrimaryDark,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                if (isSelected) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = BardahlYellow, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 3. Paiement Proposé (Chips horizontaux)
                    Text("Paiement Proposé", fontSize = 12.sp, color = TextPrimaryDark, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        paymentOptions.forEach { opt ->
                            val isSelected = paymentMethod == opt
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) BardahlYellow else DarkSurface)
                                    .border(1.dp, if (isSelected) BardahlYellow else BardahlCardBorder, RoundedCornerShape(8.dp))
                                    .clickable { paymentMethod = opt }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = opt,
                                    fontSize = 11.sp,
                                    color = if (isSelected) BardahlBlack else TextPrimaryDark,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 4. Products Selection
                    Text("Articles Bardahl (${selectedProductsList.size} sélectionnés)", fontSize = 12.sp, color = TextPrimaryDark, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))

                    // Search product
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(DarkSurface)
                            .border(1.dp, BardahlCardBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        BasicTextField(
                            value = productSearch,
                            onValueChange = { productSearch = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                            cursorBrush = SolidColor(BardahlYellow),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { innerTextField ->
                                if (productSearch.isEmpty()) {
                                    Text("Rechercher un produit à ajouter...", color = TextSecondaryDark, fontSize = 12.sp)
                                }
                                innerTextField()
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Product Quick Picker Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(DarkSurface, RoundedCornerShape(8.dp))
                            .border(1.dp, BardahlCardBorder, RoundedCornerShape(8.dp))
                            .padding(6.dp)
                    ) {
                        LazyColumn {
                            items(filteredProducts.take(30)) { prod ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val prodUpb = prod.unitsPerBox.coerceAtLeast(1)
                                            val existing = selectedProductsList.find { it.productId == prod.id || it.productReference == prod.reference }
                                            if (existing != null) {
                                                selectedProductsList = selectedProductsList.map {
                                                    if (it.productId == prod.id || it.productReference == prod.reference) {
                                                        val nextQ = if (it.quantity == 0) prodUpb else it.quantity + 1
                                                        it.copy(quantity = nextQ, unitsPerBox = prodUpb)
                                                    } else it
                                                }
                                            } else {
                                                // NEW-04: Initialiser le champ Unité à 0 lorsqu'aucune unité n'a été saisie
                                                selectedProductsList = selectedProductsList + OrderItem(
                                                    productId = prod.id,
                                                    productName = prod.name,
                                                    productReference = prod.reference,
                                                    quantity = 0,
                                                    unitPriceTtc = prod.unitPriceTtc,
                                                    unitsPerBox = prodUpb
                                                )
                                            }
                                        }
                                        .padding(vertical = 4.dp, horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = "[${prod.reference}] ${prod.name}", fontSize = 11.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(text = "${prod.unitPriceTtc} DH TTC • ${prod.packaging} (${prod.unitsPerBox} un./ctn)", fontSize = 10.sp, color = TextSecondaryDark)
                                    }
                                    Icon(Icons.Default.AddCircle, contentDescription = null, tint = BardahlYellow, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // 5. Articles dans le Devis (Liste interactive avec Cartons, Unités, Remise et Suppression)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Articles dans le Devis (${selectedProductsList.size})",
                            fontSize = 12.sp,
                            color = TextPrimaryDark,
                            fontWeight = FontWeight.Bold
                        )
                        if (selectedProductsList.isNotEmpty()) {
                            TextButton(
                                onClick = { selectedProductsList = emptyList() },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = StatusCancelled, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Tout vider", color = StatusCancelled, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (selectedProductsList.isNotEmpty()) {
                        // Quick batch discount bar for Devis
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("% Remise Rapide :", fontSize = 10.sp, color = TextSecondaryDark, fontWeight = FontWeight.Bold)
                            listOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0).forEach { pct ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        selectedProductsList = selectedProductsList.map { it.copy(discountPercentage = pct) }
                                    },
                                    label = { Text("${pct.toInt()}%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (pct == 0.0) Color.White else Color(0xFF007AFF)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = DarkSurface,
                                        labelColor = if (pct == 0.0) Color.White else Color(0xFF007AFF)
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = false,
                                        borderColor = BardahlCardBorder
                                    ),
                                    modifier = Modifier.height(26.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    if (selectedProductsList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(DarkSurface, RoundedCornerShape(8.dp))
                                .border(1.dp, BardahlCardBorder, RoundedCornerShape(8.dp))
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Aucun article sélectionné.\nCliquez sur un produit ci-dessus pour l'ajouter au devis.",
                                color = TextSecondaryDark,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            selectedProductsList.forEachIndexed { idx, item ->
                                val catalogMeta = products.find { it.id == item.productId || it.reference == item.productReference }
                                val upb = (catalogMeta?.unitsPerBox ?: item.unitsPerBox).coerceAtLeast(1)
                                val cartons = item.quantity / upb
                                val earnedFreeItem = promoAnalysis.freeItems.find { it.productId == item.productId || it.productReference == item.productReference }
                                val hasAutoPromoGift = earnedFreeItem != null && earnedFreeItem.freeQuantity > 0

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(DarkSurface)
                                        .border(1.dp, if (item.promoTag.isNotBlank()) StatusDelivered.copy(alpha = 0.5f) else BardahlCardBorder, RoundedCornerShape(10.dp))
                                        .padding(10.dp)
                                ) {
                                    // Row 1: Nom, Réf et Bouton Supprimer
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(BardahlYellow)
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Text(item.productReference, fontSize = 9.sp, fontWeight = FontWeight.Black, color = BardahlBlack)
                                                }
                                                Text(
                                                    text = item.productName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "Cond: $upb un./ctn",
                                                fontSize = 9.5.sp,
                                                color = TextSecondaryDark,
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                            if (item.promoTag.isNotBlank()) {
                                                Text(
                                                    text = "✓ ${item.promoTag}",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = StatusDelivered,
                                                    modifier = Modifier.padding(top = 2.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                selectedProductsList = selectedProductsList.filterIndexed { i, _ -> i != idx }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Supprimer l'article",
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
                                                Icon(Icons.Default.Edit, contentDescription = null, tint = if (isDegressifApplied) StatusDelivered else BardahlYellow, modifier = Modifier.size(11.dp))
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
                                                        selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
                                                            if (i == idx) itm.copy(freeQuantity = (itm.freeQuantity - 1).coerceAtLeast(0)) else itm
                                                        }
                                                    },
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Moins gratuit", tint = if (item.freeQuantity > 0) StatusDelivered else TextSecondaryDark, modifier = Modifier.size(16.dp))
                                                }
                                                Text(
                                                    text = "${item.freeQuantity}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (item.freeQuantity > 0) StatusDelivered else TextPrimaryDark,
                                                    modifier = Modifier.padding(horizontal = 2.dp)
                                                )
                                                IconButton(
                                                    onClick = {
                                                        selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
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

                                    // Row 3: Sélecteurs Cartons et Unités interactifs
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
                                                        val newQty = (item.quantity - upb).coerceAtLeast(0)
                                                        selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
                                                            if (i == idx) itm.copy(quantity = newQty, unitsPerBox = upb) else itm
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
                                                    // NEW-04: L'ajout d'un carton de 12 unités produit exactement 12 unités si aucune unité n'a été saisie
                                                    val newQty = item.quantity + upb
                                                    selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
                                                        if (i == idx) itm.copy(quantity = newQty, unitsPerBox = upb) else itm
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
                                                    if (item.quantity > 0) {
                                                        val newQty = (item.quantity - 1).coerceAtLeast(0)
                                                        selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
                                                            if (i == idx) itm.copy(quantity = newQty, unitsPerBox = upb) else itm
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
                                                    selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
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

                                    // Row 4: Remise % et Total ligne TTC (NEW-01 + PROMO-MOB-01 + NEW-03)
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
                                        // Remise % Button Chip (Clic pour ouvrir la saisie manuelle sans limite 20%)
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
                                                    tempRemiseInput = if (item.discountPercentage > 0.0) {
                                                        if (item.discountPercentage % 1.0 == 0.0) item.discountPercentage.toInt().toString() else item.discountPercentage.toString()
                                                    } else ""
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = null,
                                                    tint = when {
                                                        item.discountPercentage > 0.0 -> Color(0xFF007AFF)
                                                        isAutoPromoDiscount -> StatusDelivered
                                                        else -> TextSecondaryDark
                                                    },
                                                    modifier = Modifier.size(10.dp)
                                                )
                                                val pctLabel = if (effectiveDiscountPct % 1.0 == 0.0) effectiveDiscountPct.toInt().toString() else String.format(java.util.Locale.US, "%.1f", effectiveDiscountPct)
                                                Text(
                                                    text = when {
                                                        item.discountPercentage > 0.0 -> "-$pctLabel%"
                                                        isAutoPromoDiscount -> "-$pctLabel% (Auto)"
                                                        else -> "Remise %"
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = when {
                                                        item.discountPercentage > 0.0 -> Color(0xFF007AFF)
                                                        isAutoPromoDiscount -> StatusDelivered
                                                        else -> TextSecondaryDark
                                                    }
                                                )
                                            }
                                        }

                                        Text(
                                            text = String.format(java.util.Locale.US, "%.2f DH TTC", effectiveLineTotalTtc),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Black,
                                            color = BardahlYellow
                                        )
                                    }
                                }
                            }
                        }

                        // Distinct Gifts (Offerts automatiquement)
                        val distinctGifts = promoAnalysis.freeItems.filter { fi ->
                            !selectedProductsList.any { it.productId == fi.productId || it.productReference == fi.productReference }
                        }
                        if (distinctGifts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Cadeaux Promotionnels Distincts (Offerts) :", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                            distinctGifts.forEach { gift ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF132A1C))
                                        .border(1.dp, StatusDelivered.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("🎁 ${gift.productName}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                        Text("Réf: ${gift.productReference} • Offert automatiquement", fontSize = 10.sp, color = TextSecondaryDark)
                                        Text("+${gift.freeQuantity} Unité(s) Gratuite(s) (0.00 DH)", fontSize = 10.sp, fontWeight = FontWeight.Black, color = StatusDelivered)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(StatusDelivered.copy(alpha = 0.2f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("GRATUIT 100%", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Step: Promotions & Offres Commerciales
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Promotions & Offres Commerciales",
                                fontSize = 13.sp,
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
                            "Sélectionnez une offre Bardahl ou laissez l'application automatique :",
                            fontSize = 11.sp,
                            color = TextSecondaryDark
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        var promoMenuExpanded by remember { mutableStateOf(false) }
                        val selectedPromoObj = promotions.find { it.id == selectedPromoId }
                        val selectedLabel = when (selectedPromoId) {
                            "AUTO" -> "✨ Application Automatique (Recommandé — selon articles commandés)"
                            "NONE" -> "🚫 Aucune Promotion (Appliquer le tarif standard sans offre)"
                            else -> selectedPromoObj?.name ?: "Offre sélectionnée"
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { promoMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = DarkSurface,
                                    contentColor = TextPrimaryDark
                                ),
                                border = androidx.compose.foundation.BorderStroke(1.dp, BardahlYellow.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = selectedLabel,
                                        color = if (selectedPromoId == "AUTO") BardahlYellow else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = BardahlYellow)
                                }
                            }

                            DropdownMenu(
                                expanded = promoMenuExpanded,
                                onDismissRequest = { promoMenuExpanded = false },
                                modifier = Modifier.background(DarkSurface)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("✨ Application Automatique (Recommandé — selon articles commandés)", fontSize = 12.sp, color = BardahlYellow, fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        selectedPromoId = "AUTO"
                                        promoMenuExpanded = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("🚫 Aucune Promotion (Appliquer le tarif standard sans offre)", fontSize = 12.sp, color = TextSecondaryDark) },
                                    onClick = {
                                        selectedPromoId = "NONE"
                                        promoMenuExpanded = false
                                        selectedProductsList = selectedProductsList.map { it.copy(discountPercentage = 0.0, promoTag = "") }
                                    }
                                )
                                if (promotions.isNotEmpty()) {
                                    HorizontalDivider(color = BardahlCardBorder)
                                    promotions.filter { it.isActive }.forEach { promo ->
                                        val famList = if (promo.targetType == PromoTargetType.FAMILY) com.bardahl.maroc.util.PromotionEngine.getTargetFamilyList(promo) else emptyList()
                                        val targetStr = if (promo.targetType == PromoTargetType.FAMILY) {
                                            if (famList.size > 1) "Familles ${famList.joinToString(", ")}" else "Famille ${famList.firstOrNull() ?: promo.targetFamily ?: ""}"
                                        } else (promo.targetProductName ?: promo.targetProductRef ?: "")

                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(promo.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimaryDark)
                                                    Text("Cible: $targetStr • Seuil: ${promo.threshold.toInt()} ${if (promo.type == PromotionType.TYPE_4) "DH" else "cartons"}", fontSize = 10.sp, color = TextSecondaryDark)
                                                }
                                            },
                                            onClick = {
                                                selectedPromoId = promo.id
                                                promoMenuExpanded = false
                                                applyPromotionToDevis(promo)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // PROMO-ALL-02: Sélecteur manuel de produit filtré par famille lorsqu'une promotion Famille est sélectionnée
                        if (selectedPromoObj != null && selectedPromoObj.targetType == PromoTargetType.FAMILY) {
                            val familyProducts = com.bardahl.maroc.util.PromotionEngine.productsForFamilyPromo(products, selectedPromoObj)
                            val famList = com.bardahl.maroc.util.PromotionEngine.getTargetFamilyList(selectedPromoObj)
                            val famLabel = if (famList.isNotEmpty()) famList.joinToString(", ") else (selectedPromoObj.targetFamily ?: "Famille")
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
                                                } else if (!isProductInPromoFamily(chosen, selectedPromoObj)) {
                                                    Toast.makeText(context, "Refusé : ce produit n'appartient pas à la famille de la promotion.", Toast.LENGTH_LONG).show()
                                                } else {
                                                    val upb = if (chosen.unitsPerBox > 0) chosen.unitsPerBox else 12
                                                    val ctns = (familyPromoCartonsInput.toIntOrNull() ?: 1).coerceAtLeast(1)
                                                    val addUnits = ctns * upb
                                                    val existingIdx = selectedProductsList.indexOfFirst { it.productId == chosen.id || it.productReference == chosen.reference }
                                                    selectedProductsList = if (existingIdx >= 0) {
                                                        selectedProductsList.mapIndexed { idx, itm ->
                                                            if (idx == existingIdx) itm.copy(quantity = itm.quantity + addUnits, promoTag = selectedPromoObj.name) else itm
                                                        }
                                                    } else {
                                                        selectedProductsList + OrderItem(
                                                            productId = chosen.id,
                                                            productName = chosen.name,
                                                            productReference = chosen.reference,
                                                            quantity = addUnits,
                                                            unitPriceTtc = chosen.unitPriceTtc,
                                                            unitsPerBox = upb,
                                                            promoTag = selectedPromoObj.name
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

                        // Full validation status card for specifically chosen promotion
                        if (promoAnalysis.selectedPromoStatus != null) {
                            val status = promoAnalysis.selectedPromoStatus
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (status.isReached) StatusDelivered.copy(alpha = 0.12f) else Color(0xFFFF9500).copy(alpha = 0.12f))
                                    .border(1.dp, if (status.isReached) StatusDelivered else Color(0xFFFF9500), RoundedCornerShape(8.dp))
                                    .padding(10.dp)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                if (status.isReached) Icons.Default.CheckCircle else Icons.Default.Warning,
                                                contentDescription = null,
                                                tint = if (status.isReached) StatusDelivered else Color(0xFFFF9500),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                if (status.isReached) "✓ Offre Validée et Appliquée !" else "⚠️ Condition Non Atteinte",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (status.isReached) StatusDelivered else Color(0xFFFF9500)
                                            )
                                        }
                                        Text(
                                            "${status.currentValue.toInt()} / ${status.threshold.toInt()} ${status.unitLabel}",
                                            fontWeight = FontWeight.Black,
                                            fontSize = 11.sp,
                                            color = if (status.isReached) StatusDelivered else Color(0xFFFF9500)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        if (status.isReached)
                                            "La condition sur ${status.targetLabel} est validée (${status.currentValue.toInt()} ${status.unitLabel}). Tous les avantages ont été appliqués sur votre devis."
                                        else
                                            "Il manque ${status.missingValue.toInt()} ${status.unitLabel} sur ${status.targetLabel} pour débloquer cette offre (actuel: ${status.currentValue.toInt()} / seuil: ${status.threshold.toInt()}).",
                                        fontSize = 11.sp,
                                        color = TextPrimaryDark
                                    )

                                    if (!status.isReached && status.promo.targetType != PromoTargetType.FAMILY) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Button(
                                            onClick = { applyPromotionToDevis(status.promo) },
                                            colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow, contentColor = BardahlBlack),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text("⚡ Activer l'offre automatiquement", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    // LIVE STOCK DEDUCTION BOX
                                    Spacer(modifier = Modifier.height(8.dp))
                                    val chosenPromo = status.promo
                                    val famList = if (chosenPromo.targetType == PromoTargetType.FAMILY) com.bardahl.maroc.util.PromotionEngine.getTargetFamilyList(chosenPromo) else emptyList()
                                    val targetProds = if (chosenPromo.targetType == PromoTargetType.FAMILY) {
                                        val inCart = selectedProductsList.filter { sp ->
                                            val meta = products.find { it.id == sp.productId || it.reference == sp.productReference }
                                            com.bardahl.maroc.util.PromotionEngine.categoryMatchesFamilies(meta?.categoryId, famList)
                                        }
                                        // PROMO-ALL-02 : aucun produit de la famille n'est proposé/présélectionné automatiquement
                                        inCart.mapNotNull { sp -> products.find { it.id == sp.productId || it.reference == sp.productReference } }
                                    } else {
                                        val refs = if (chosenPromo.targetProductRefs.isNotEmpty()) chosenPromo.targetProductRefs else listOfNotNull(chosenPromo.targetProductRef)
                                        val matched = products.filter { p ->
                                            refs.any { r -> r.equals(p.reference, ignoreCase = true) || r.equals(p.code, ignoreCase = true) || r.equals(p.id, ignoreCase = true) }
                                        }
                                        if (matched.isNotEmpty()) matched else products.take(1)
                                    }

                                    if (targetProds.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF141923))
                                                .border(1.dp, BardahlCardBorder, RoundedCornerShape(6.dp))
                                                .padding(8.dp)
                                        ) {
                                            Column {
                                                Text(
                                                    "📦 QUANTITÉ RESTANTE DE PRODUIT (STOCK DISPONIBLE) :",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BardahlYellow
                                                )
                                                Text(
                                                    "Déduction en temps réel selon articles du devis & cadeaux offerts",
                                                    fontSize = 9.sp,
                                                    color = TextSecondaryDark
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                targetProds.forEach { p ->
                                                    val inDevisQty = selectedProductsList.filter { it.productId == p.id || it.productReference == p.reference }.sumOf { it.quantity + it.freeQuantity }
                                                    val remainingStock = (p.stockQuantity - inDevisQty).coerceAtLeast(0)
                                                    val upb = if (p.unitsPerBox > 0) p.unitsPerBox else 12
                                                    val remainingCartons = remainingStock / upb

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 2.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "[${p.reference}] ${p.name}",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = TextPrimaryDark,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(4.dp))
                                                                .background(StatusDelivered.copy(alpha = 0.15f))
                                                                .border(1.dp, StatusDelivered.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                "Restant : $remainingStock un. ($remainingCartons cartons)",
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = StatusDelivered
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Promotions Conflict Arbitrage Chips
                        if (promoAnalysis.conflicts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = Color(0xFFFF9500)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFF9500), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Arbitrage Promotionnel (Plusieurs offres applicables)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9500))
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                promoAnalysis.conflicts.forEach { conflict ->
                                    Text("${conflict.targetDisplay} :", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BardahlYellow)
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
                                                    Text("${opt.promo.name}$extra$gift$bon", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (isChosen) BardahlBlack else Color.White)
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
                                }
                            }
                        }

                        if (promoAnalysis.appliedPromotions.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            promoAnalysis.appliedPromotions.forEach { ap ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(DarkSurface, RoundedCornerShape(6.dp))
                                        .border(1.dp, StatusDelivered.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ap.name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimaryDark)
                                        Text("${ap.targetDisplay} • Atteint: ${ap.conditionReached}", fontSize = 10.sp, color = TextSecondaryDark)
                                    }
                                    if (ap.discountPercent > 0) {
                                        Text("-${ap.discountPercent}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF007AFF))
                                    }
                                    if (!ap.giftSummary.isNullOrBlank()) {
                                        Text("🎁 ${ap.giftSummary}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StatusDelivered)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Summary Total Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BardahlYellow.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                            .border(1.dp, BardahlYellow.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Devis TTC", fontWeight = FontWeight.Bold, color = BardahlYellow)
                            Text(String.format("%.2f DH", totalTtc), fontWeight = FontWeight.Black, color = BardahlYellow, fontSize = 16.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Action Buttons
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Annuler", color = TextPrimaryDark)
                    }

                    Button(
                        onClick = {
                            val client = selectedClient
                            if (client == null) {
                                clientError = true
                                Toast.makeText(context, "Client manquant : veuillez rechercher et sélectionner un client.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            val validItems = selectedProductsList.filter { it.quantity > 0 || it.freeQuantity > 0 }
                            if (validItems.isEmpty()) {
                                Toast.makeText(context, "Veuillez saisir une quantité supérieure à 0 pour au moins un produit.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }

                            // PROMO-ALL-02 : contrôle d'appartenance à la famille avant validation
                            val manualFamilyPromo = promotions.find { it.id == selectedPromoId && it.targetType == PromoTargetType.FAMILY }
                            if (manualFamilyPromo != null) {
                                val outside = validItems.filter { it.promoTag == manualFamilyPromo.name }.filter { itm ->
                                    val prod = products.find { p -> p.id == itm.productId || p.reference == itm.productReference }
                                    !isProductInPromoFamily(prod ?: return@filter true, manualFamilyPromo)
                                }
                                if (outside.isNotEmpty()) {
                                    Toast.makeText(context, "Refusé : ${outside.joinToString(", ") { it.productReference }} n'appartient pas à la famille de la promotion « ${manualFamilyPromo.name} ».", Toast.LENGTH_LONG).show()
                                    return@Button
                                }
                            }

                            // PROMO-01 & WEB-01: Conserver et inclure toutes les gratuités (auto & manuelles, multi-références)
                            // (index d'origine conservé pour lire la bonne remise promo de chaque ligne)
                            val finalPurchasedItems = selectedProductsList.withIndex()
                                .filter { (_, itm) -> itm.quantity > 0 || itm.freeQuantity > 0 }
                                .map { (idx, item) ->
                                val promoDiscount = promoAnalysis.lineDiscounts[idx] ?: 0.0
                                val finalPct = if (item.discountPercentage > 0.0) item.discountPercentage else promoDiscount
                                val earnedFreeItem = promoAnalysis.freeItems.find { it.productId == item.productId || it.productReference == item.productReference }
                                val effectiveFree = when {
                                    earnedFreeItem != null && earnedFreeItem.freeQuantity > 0 -> earnedFreeItem.freeQuantity
                                    item.freeQuantity > 0 -> item.freeQuantity
                                    isEditMode && item.quantity == item.initialQuantity && item.initialFreeQuantity > 0 -> item.initialFreeQuantity
                                    else -> 0
                                }
                                val promoUnitPrice = promoAnalysis.appliedUnitPrices[idx]
                                val effectiveUnitPrice = if (promoUnitPrice != null && !item.isPriceModified) promoUnitPrice else item.unitPriceTtc
                                item.copy(
                                    unitPriceTtc = effectiveUnitPrice,
                                    discountPercentage = finalPct,
                                    freeQuantity = effectiveFree
                                )
                            }

                            val distinctPromoGifts = promoAnalysis.freeItems.filter { fi ->
                                !selectedProductsList.any { it.productId == fi.productId || it.productReference == fi.productReference }
                            }
                            val combinedItems = finalPurchasedItems + distinctPromoGifts
                            val totalFreeCount = combinedItems.sumOf { it.freeQuantity }
                            val autoPromoSummary = if (promoAnalysis.appliedPromotions.isNotEmpty()) {
                                promoAnalysis.appliedPromotions.joinToString(" | ") {
                                    it.name +
                                        (if (it.discountPercent > 0) " (${it.discountPercent.toInt()}%)" else "") +
                                        (if (it.giftSummary != null) " [${it.giftSummary}]" else "") +
                                        (if (it.voucherAmount > 0) " [Bon -${it.voucherAmount.toInt()} DH]" else "")
                                }
                            } else null

                            val finalDevis = Devis(
                                id = initialDevis?.id ?: java.util.UUID.randomUUID().toString(),
                                devisNumber = initialDevis?.devisNumber ?: suggestedDevisNumber,
                                commercialId = initialDevis?.commercialId?.ifBlank { currentUser?.id ?: "comm_bardahl" } ?: (currentUser?.id ?: "comm_bardahl"),
                                commercialName = initialDevis?.commercialName?.ifBlank { currentUser?.firstName ?: "Commercial Bardahl" } ?: (currentUser?.firstName ?: "Commercial Bardahl"),
                                commercialEmail = initialDevis?.commercialEmail?.ifBlank { currentUser?.email ?: "" } ?: (currentUser?.email ?: ""),
                                clientId = client.id,
                                clientName = client.companyName,
                                clientIce = client.ice,
                                clientCity = client.city,
                                clientAddress = client.address,
                                clientPhone = client.phone,
                                date = initialDevis?.date ?: SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()),
                                validityDate = initialDevis?.validityDate ?: "",
                                status = initialDevis?.status ?: DevisStatus.EN_ATTENTE,
                                items = combinedItems,
                                paymentMethod = paymentMethod,
                                modeExpedition = modeExpedition,
                                remarque = remarque,
                                promoNote = if (selectedPromoId == "NONE") null else autoPromoSummary,
                                selectedPromoId = selectedPromoId,
                                remisePercent = initialDevis?.remisePercent ?: 0.0,
                                remiseMontant = initialDevis?.remiseMontant ?: 0.0,
                                voucherDiscount = voucherDiscount,
                                totalFreeItems = totalFreeCount,
                                totalHt = totalHt,
                                totalDiscount = totalLineDiscountAmount + voucherDiscount,
                                totalTva = totalTva,
                                totalTtc = totalTtc,
                                convertedOrderNumber = initialDevis?.convertedOrderNumber,
                                convertedOrderId = initialDevis?.convertedOrderId,
                                convertedAt = initialDevis?.convertedAt
                            )
                            onDevisCreated(finalDevis)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = BardahlYellow),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (isEditMode) "Mettre à jour" else "Enregistrer", color = BardahlBlack, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // PRIX-01: Dialog de modification du prix unitaire TTC pour Devis
    if (itemIndexToEditPrice != null) {
        val targetIdx = itemIndexToEditPrice!!
        val currentTargetItem = selectedProductsList.getOrNull(targetIdx)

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
                            text = "Règle métier devis : Le commercial est autorisé à modifier le prix unitaire directement. Le montant du devis et les promotions associées seront recalculés automatiquement.",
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
                                selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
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

        // NEW-01: Dialog de saisie manuelle libre de la remise commerciale (%) par article
        if (itemIndexToEditRemise != null) {
            val targetIdx = itemIndexToEditRemise!!
            val currentTargetItem = selectedProductsList.getOrNull(targetIdx)
            if (currentTargetItem != null) {
                var tempRemiseInput by remember(targetIdx) {
                    mutableStateOf(if (currentTargetItem.discountPercentage > 0.0) String.format(Locale.US, "%.1f", currentTargetItem.discountPercentage).removeSuffix(".0") else "0")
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
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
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
                                    selectedProductsList = selectedProductsList.mapIndexed { i, itm ->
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
