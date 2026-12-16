import jsPDF from 'jspdf'
import 'jspdf-autotable'
import { BARDAHL_LOGO_BASE64 } from './logoBase64'
import { BARDAHL_COMPANY_INFO } from '../data/companyData'

/**
 * Renders a single order page into the provided jsPDF document instance.
 */
export function renderOrderPage(doc, order) {
  // 1. Top Header Bar & Official Bardahl Logo
  doc.setFillColor(255, 208, 0)
  doc.rect(0, 0, 210, 5, 'F')

  // Draw Official Bardahl Logo Image (Checkered Flag + Yellow Background)
  try {
    doc.addImage(BARDAHL_LOGO_BASE64, 'PNG', 14, 8, 52, 32)
  } catch (e) {
    console.error("Error drawing logo base64:", e)
  }

  // Top Far-Right Aligned Official Company Registration
  doc.setFontSize(13)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(13, 15, 18)
  doc.text(BARDAHL_COMPANY_INFO.name, 196, 13, { align: 'right' })

  doc.setFontSize(6.8)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(50, 50, 50)
  doc.text(BARDAHL_COMPANY_INFO.capital, 196, 17.5, { align: 'right' })
  doc.text(BARDAHL_COMPANY_INFO.address, 196, 21.5, { align: 'right' })
  doc.text("Tél. : " + BARDAHL_COMPANY_INFO.phones, 196, 25.5, { align: 'right' })
  doc.text("Email : " + BARDAHL_COMPANY_INFO.email + " - Site web : " + BARDAHL_COMPANY_INFO.website, 196, 29.5, { align: 'right' })
  doc.text("R.C. : " + BARDAHL_COMPANY_INFO.rc + " - T.P. : " + BARDAHL_COMPANY_INFO.tp + " - I.F. : " + BARDAHL_COMPANY_INFO.if, 196, 33.5, { align: 'right' })
  doc.text("C.N.S.S. : " + BARDAHL_COMPANY_INFO.cnss + " - ICE : " + BARDAHL_COMPANY_INFO.ice, 196, 37.5, { align: 'right' })

  // Golden Divider Bar
  doc.setDrawColor(255, 208, 0)
  doc.setLineWidth(1.2)
  doc.line(14, 41, 196, 41)

  // 2. Document Title Box
  doc.setFillColor(20, 23, 31)
  doc.roundedRect(14, 48, 182, 12, 2, 2, 'F')
  doc.setTextColor(255, 208, 0)
  doc.setFontSize(11)
  doc.setFont('helvetica', 'bold')
  doc.text("BON DE COMMANDE N° : " + (order.orderNumber || "BC-10/26-0001"), 18, 56)

  doc.setTextColor(255, 255, 255)
  doc.setFontSize(9)
  doc.setFont('helvetica', 'normal')
  doc.text("Casablanca, le : " + (order.date || new Date().toISOString().substring(0, 10)), 140, 56)

  // 3. Client & Commercial & Mode Expédition Box
  doc.setFillColor(248, 249, 250)
  doc.setDrawColor(226, 232, 240)
  doc.roundedRect(14, 64, 182, 34, 3, 3, 'FD')

  doc.setTextColor(13, 15, 18)
  doc.setFontSize(9.5)
  doc.setFont('helvetica', 'bold')
  doc.text("INFORMATIONS CLIENT", 18, 71)
  doc.text("MODALITÉS DE LA COMMANDE", 115, 71)

  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(74, 85, 104)
  doc.text("Raison Sociale : " + (order.clientName || "-"), 18, 77)
  doc.text("Commercial Responsable : " + (order.commercialName || "Direction Bardahl"), 18, 83)
  doc.text("Code I.C.E. Client : " + (order.clientIce || "-"), 18, 89)
  doc.text("Ville : " + (order.clientCity || "-"), 18, 95)

  const orderStatusLabels = {
    VALIDATED: 'Validée',
    EN_ATTENTE: 'En Attente',
    DRAFT: 'En Attente',
    SENT: 'Envoyée',
    DELIVERED: 'Livrée',
    CANCELLED: 'Annulée'
  }
  const formattedOrderStatus = orderStatusLabels[String(order.status || 'VALIDATED').toUpperCase()] || order.status || 'Validée'

  doc.text("Mode de Paiement : " + (order.paymentMethod || "Chèque"), 115, 77)
  doc.text("Mode d'Expédition : " + (order.modeExpedition || "Transport Bardahl"), 115, 83)
  doc.text("Statut Commande : " + formattedOrderStatus, 115, 89)

  // 4. Products Table (With Robust Fallback for Items)
  let itemsList = (order.items && order.items.length > 0)
    ? order.items
    : (order.products && order.products.length > 0)
    ? order.products
    : []

  if (itemsList.length === 0) {
    const totalTtc = order.totalTtc || 165.0
    itemsList = [
      {
        reference: '34131',
        productName: 'Bardahl XTRA 10W40 1L (Huile Moteur)',
        qty: 1,
        qtyGratuit: 0,
        priceTtc: totalTtc,
        remise: 0
      }
    ]
  }

  const rows = itemsList.map(i => {
    const ref = i.reference || i.productReference || i.code || '34131'
    const name = i.productName || i.name || i.product_name || 'Produit Bardahl'

    // CMD-03: Respect 0 quantity for pure gift lines (do not fallback to 1)
    const rawQty = (i.qty !== undefined && i.qty !== null) ? i.qty : ((i.quantity !== undefined && i.quantity !== null) ? i.quantity : 0)
    let qty = parseInt(rawQty, 10)
    if (isNaN(qty) || qty < 0) qty = 0

    const qtyGratuit = parseInt(i.qtyGratuit || i.freeQuantity || i.freeQty || 0, 10)
    let priceTtc = parseFloat(i.priceTtc || i.unitPriceTtc || i.unit_price || i.price || 0)
    const remisePercent = parseFloat(i.remisePercent || i.remise || i.discountPercent || 0)

    // CMD-03: Sur une ligne de produit uniquement offert (ou cadeau promo/échantillon):
    // La quantité achetée doit être égale à 0, le prix unitaire et le total à 0,00 DH TTC
    const isPureGift = (qty === 0 || priceTtc === 0 || String(i.promoTag || '').includes('Offert') || String(i.promoTag || '').includes('Cadeau')) && qtyGratuit > 0
    if (isPureGift) {
      qty = 0
      priceTtc = 0
    }

    const puNetTtc = isPureGift ? 0 : (priceTtc * (1 - remisePercent / 100))
    const lineNet = puNetTtc * qty
    const gratuitText = qtyGratuit > 0 ? `+${qtyGratuit} Offert` : '-'
    const remiseText = isPureGift ? '-' : (remisePercent > 0 ? `${remisePercent}%` : '-')

    return [
      ref,
      name,
      qty.toString(),
      gratuitText,
      priceTtc.toFixed(2) + " DH",
      remiseText,
      puNetTtc.toFixed(2) + " DH",
      lineNet.toFixed(2) + " DH"
    ]
  })

  doc.autoTable({
    startY: 102,
    head: [['Réf.', 'Désignation', 'Qté', 'Gratuité', 'P.U. TTC', 'Remise', 'P.U. Net TTC', 'Total Net TTC']],
    body: rows,
    headStyles: {
      fillColor: [20, 23, 31],
      textColor: [255, 208, 0],
      fontStyle: 'bold',
      fontSize: 7.5
    },
    columnStyles: {
      0: { cellWidth: 18, fontStyle: 'bold' },
      1: { cellWidth: 'auto' },
      2: { cellWidth: 12, halign: 'center' },
      3: { cellWidth: 17, halign: 'center' },
      4: { cellWidth: 20, halign: 'right' },
      5: { cellWidth: 13, halign: 'center' },
      6: { cellWidth: 22, halign: 'right' },
      7: { cellWidth: 24, halign: 'right', fontStyle: 'bold' }
    },
    bodyStyles: {
      fontSize: 7.5,
      textColor: [26, 32, 44]
    },
    alternateRowStyles: {
      fillColor: [247, 250, 252]
    },
    theme: 'grid'
  })

  // 5. Remarques, Totals & Signatures
  let finalY = doc.lastAutoTable.finalY + 5

  // Optional Remarque / Promo Note Box if specified
  const hasRemarque = order.remarque && order.remarque.trim()
  const hasPromoNote = order.promoNote && order.promoNote.trim()
  const hasAppliedPromos = Array.isArray(order.appliedPromotions) && order.appliedPromotions.length > 0

  if (hasRemarque || hasPromoNote || hasAppliedPromos) {
    // 1. Gather all promo items cleanly
    const promoItems = []

    if (hasAppliedPromos) {
      order.appliedPromotions.forEach(ap => {
        let label = (ap.name || 'Offre Bardahl').trim()
        let details = []
        if (ap.discountPercent > 0) details.push(`Remise : ${ap.discountPercent}%`)
        if (ap.giftSummary) details.push(ap.giftSummary)
        if (ap.voucherAmount > 0) details.push(`Bon d'achat : -${parseFloat(ap.voucherAmount).toFixed(2)} DH`)
        promoItems.push(details.length > 0 ? `${label} (${details.join(', ')})` : label)
      })
    } else if (hasPromoNote) {
      // Split by '|' or newlines if multiple promos were concatenated
      const rawParts = order.promoNote.split(/\s*\|\s*|\n/).map(s => s.trim()).filter(Boolean)
      rawParts.forEach(p => promoItems.push(p))
    }

    const boxX = 14
    const boxWidth = 182
    const contentX = 20
    const maxContentWidth = 170

    // Prepare line drawing items
    const linesToDraw = []

    if (promoItems.length > 0) {
      linesToDraw.push({
        type: 'promoTitle',
        text: 'OFFRE PROMOTIONNELLE & AVANTAGES APPLIQUÉS :'
      })

      promoItems.forEach(item => {
        const itemText = `•  ${item}`
        const wrapped = doc.splitTextToSize(itemText, maxContentWidth)
        wrapped.forEach((wLine, idx) => {
          linesToDraw.push({
            type: 'promoItem',
            text: idx === 0 ? wLine : `    ${wLine}`
          })
        })
      })
    }

    if (hasRemarque) {
      if (promoItems.length > 0) {
        linesToDraw.push({ type: 'spacer', height: 2 })
      }
      linesToDraw.push({
        type: 'remarqueTitle',
        text: 'INSTRUCTIONS DE LIVRAISON / REMARQUES :'
      })
      const wrappedRem = doc.splitTextToSize(order.remarque.trim(), maxContentWidth)
      wrappedRem.forEach(wLine => {
        linesToDraw.push({
          type: 'remarqueText',
          text: wLine
        })
      })
    }

    // Calculate dynamic box height based on actual lines
    const paddingTop = 3.5
    const paddingBottom = 3.5
    const lineHeight = 4.0
    let calculatedHeight = paddingTop + paddingBottom

    linesToDraw.forEach(l => {
      if (l.type === 'spacer') calculatedHeight += (l.height || 2)
      else if (l.type === 'promoTitle' || l.type === 'remarqueTitle') calculatedHeight += 4.5
      else calculatedHeight += lineHeight
    })

    const boxHeight = Math.max(calculatedHeight, 13)

    // Check page overflow before drawing
    if (finalY + boxHeight + 46 > 275) {
      doc.addPage()
      finalY = 20
    }

    // Draw the clean rounded frame with Bardahl Yellow border
    doc.setFillColor(254, 252, 243) // Warm subtle tinted background
    doc.setDrawColor(255, 208, 0)   // Bardahl Yellow border
    doc.setLineWidth(0.4)
    doc.roundedRect(boxX, finalY, boxWidth, boxHeight, 2.5, 2.5, 'FD')

    // Yellow left accent indicator bar
    doc.setFillColor(255, 208, 0)
    doc.roundedRect(boxX, finalY, 2.5, boxHeight, 1, 1, 'F')

    // Render the text items inside the box
    let curY = finalY + paddingTop + 2.5
    linesToDraw.forEach(l => {
      if (l.type === 'spacer') {
        curY += (l.height || 2)
      } else if (l.type === 'promoTitle') {
        doc.setFontSize(8)
        doc.setFont('helvetica', 'bold')
        doc.setTextColor(13, 15, 18)
        doc.text(l.text, contentX, curY)
        curY += 4.2
      } else if (l.type === 'promoItem') {
        doc.setFontSize(7.8)
        doc.setFont('helvetica', 'normal')
        doc.setTextColor(45, 55, 72)
        doc.text(l.text, contentX, curY)
        curY += lineHeight
      } else if (l.type === 'remarqueTitle') {
        doc.setFontSize(8)
        doc.setFont('helvetica', 'bold')
        doc.setTextColor(13, 15, 18)
        doc.text(l.text, contentX, curY)
        curY += 4.2
      } else if (l.type === 'remarqueText') {
        doc.setFontSize(7.8)
        doc.setFont('helvetica', 'normal')
        doc.setTextColor(74, 85, 104)
        doc.text(l.text, contentX, curY)
        curY += lineHeight
      }
    })

    finalY += boxHeight + 5
  }

  // Totals Box Right
  const totalFreeUnits = itemsList.reduce((sum, it) => sum + (parseInt(it.qtyGratuit || it.freeQuantity || it.freeQty || 0, 10)), 0)
  const hasVoucher = (parseFloat(order.voucherDiscount) || 0) > 0
  const hasAvoir = (parseFloat(order.avoirDeduction) || 0) > 0
  const totalsBoxHeight = (totalFreeUnits > 0 ? 46 : 38) + (order.totalDiscount > 0 ? 8 : 0) + (hasVoucher ? 8 : 0) + (hasAvoir ? 8 : 0)

  doc.setFillColor(248, 249, 250)
  doc.setDrawColor(203, 213, 224)
  doc.roundedRect(118, finalY, 78, totalsBoxHeight, 3, 3, 'FD')

  let tY = finalY + 7
  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(45, 55, 72)
  doc.text("Montant H.T. :", 123, tY)
  doc.text((order.totalHt || (order.totalTtc / 1.20) || 0).toFixed(2) + " DH", 191, tY, { align: 'right' })

  if (totalFreeUnits > 0) {
    tY += 6
    doc.setTextColor(56, 142, 60)
    doc.setFont('helvetica', 'bold')
    doc.text("Articles Offerts :", 123, tY)
    doc.text(`+${totalFreeUnits} U (0.00 DH)`, 191, tY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  if (order.totalDiscount > 0) {
    tY += 6
    doc.setTextColor(229, 57, 53)
    doc.setFont('helvetica', 'bold')
    doc.text("Remise Accordée :", 123, tY)
    doc.text("-" + order.totalDiscount.toFixed(2) + " DH", 191, tY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  if (hasVoucher) {
    tY += 6
    doc.setTextColor(230, 81, 0)
    doc.setFont('helvetica', 'bold')
    doc.text("Bon d'Achat :", 123, tY)
    doc.text("-" + parseFloat(order.voucherDiscount).toFixed(2) + " DH", 191, tY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  if (hasAvoir) {
    tY += 6
    doc.setTextColor(0, 150, 136)
    doc.setFont('helvetica', 'bold')
    doc.text("Avoir / Régularisation :", 123, tY)
    doc.text("-" + parseFloat(order.avoirDeduction).toFixed(2) + " DH", 191, tY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  tY += 6
  doc.text("TVA (20%) :", 123, tY)
  doc.text((order.totalTva || (order.totalTtc - (order.totalTtc / 1.20)) || 0).toFixed(2) + " DH", 191, tY, { align: 'right' })

  // Total Net TTC Banner
  tY += 5
  doc.setFillColor(255, 208, 0)
  doc.roundedRect(121, tY, 72, 9, 2, 2, 'F')
  doc.setFontSize(10)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(13, 15, 18)
  doc.text("TOTAL NET TTC :", 124, tY + 6.5)
  doc.text((order.totalTtc || 0).toFixed(2) + " DH", 190, tY + 6.5, { align: 'right' })

  // Signatures Left & Right Boxes
  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(26, 32, 44)
  doc.text("Signature et Cachet du Client :", 14, finalY + 6)
  doc.setFontSize(7.5)
  doc.setFont('helvetica', 'normal')
  doc.text("(Mention obligatoire 'Lu et Approuvé')", 14, finalY + 10)

  doc.setDrawColor(203, 213, 224)
  doc.roundedRect(14, finalY + 13, 98, 28, 2, 2, 'D')

  // Footer
  doc.setDrawColor(255, 208, 0)
  doc.line(14, 280, 196, 280)
  doc.setFontSize(7)
  doc.setTextColor(113, 128, 150)
  doc.text(BARDAHL_COMPANY_INFO.footerLegal, 105, 285, { align: 'center' })
}

export function generateOrderPdf(order) {
  const doc = new jsPDF()
  renderOrderPage(doc, order)
  doc.save(`${order.orderNumber || 'Bon_de_Commande'}.pdf`)
}

/**
 * § 17 & § 18.13-14 : Génération groupée d'un seul fichier PDF contenant plusieurs bons de commande.
 * Chaque bon est rendu sur une page distincte sans chevauchement.
 */
export function generateMultipleOrdersPdf(ordersList = []) {
  if (!ordersList || ordersList.length === 0) return
  const doc = new jsPDF()
  ordersList.forEach((order, idx) => {
    if (idx > 0) {
      doc.addPage()
    }
    renderOrderPage(doc, order)
  })
  const dateStr = new Date().toISOString().substring(0, 10)
  doc.save(`Bons_de_Commande_Groupes_${ordersList.length}_Bardahl_${dateStr}.pdf`)
}

/**
 * Generate Professional Client Financial & CA Statement PDF Report
 */
export function generateClientPdf(client, clientOrders = []) {
  const doc = new jsPDF()

  // 1. Top Header Bar & Official Bardahl Logo
  doc.setFillColor(255, 208, 0)
  doc.rect(0, 0, 210, 5, 'F')

  try {
    doc.addImage(BARDAHL_LOGO_BASE64, 'PNG', 14, 8, 52, 32)
  } catch (e) {
    console.error("Error drawing logo base64:", e)
  }

  // Right Aligned Company Information
  doc.setFontSize(13)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(13, 15, 18)
  doc.text("BARDAHL - MAGHREB", 196, 15, { align: 'right' })

  doc.setFontSize(7.5)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(50, 50, 50)
  doc.text("S.A. au Capital de 1.800.000 DHs", 196, 20, { align: 'right' })
  doc.text("107, Rue Amir Abdelkader - CASABLANCA 20 300", 196, 24, { align: 'right' })
  doc.text("Tél. : 05 22 61 89 56 - Fax : 05 22 62 03 05", 196, 28, { align: 'right' })
  doc.text("E-mail : bardahlmaghreb@menara.ma | www.bardahl.ma", 196, 32, { align: 'right' })
  doc.text("R.C. 44907 Casa - B.P. 2177 - Patente 31400690 - I.F. : 01620063", 196, 36, { align: 'right' })
  doc.text("C.C.P. Rabat 147213 P - C.N.S.S. 1601716 - I.C.E. : 000084015000037", 196, 40, { align: 'right' })

  // Golden Divider Line
  doc.setDrawColor(255, 208, 0)
  doc.setLineWidth(1)
  doc.line(14, 44, 196, 44)

  // 2. Document Title Box
  doc.setFillColor(20, 23, 31)
  doc.roundedRect(14, 48, 182, 12, 2, 2, 'F')
  doc.setTextColor(255, 208, 0)
  doc.setFontSize(11)
  doc.setFont('helvetica', 'bold')
  doc.text("FICHE & RELEVÉ DU CHIFFRE D'AFFAIRES CLIENT", 18, 56)

  doc.setTextColor(255, 255, 255)
  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'normal')
  doc.text("Édité le : " + new Date().toLocaleDateString('fr-FR'), 190, 56, { align: 'right' })

  // 3. Client Informations Card Box
  doc.setFillColor(248, 249, 250)
  doc.setDrawColor(226, 232, 240)
  doc.roundedRect(14, 64, 182, 30, 3, 3, 'FD')

  doc.setTextColor(13, 15, 18)
  doc.setFontSize(9.5)
  doc.setFont('helvetica', 'bold')
  doc.text("INFORMATIONS DE L'ENTREPRISE", 18, 71)
  doc.text("VILLE & CONTACT", 115, 71)

  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(74, 85, 104)
  doc.text("Raison Sociale : " + (client.companyName || "-"), 18, 77)
  doc.text("ICE : " + (client.ice || "-") + "  |  RC : " + (client.rc || "-"), 18, 83)
  doc.text("Secteur / Type : " + (client.type || "Garage"), 18, 89)

  doc.text("Ville / Adresse : " + (client.city || "-") + " (" + (client.address || "-") + ")", 115, 77)
  doc.text("Téléphone : " + (client.phone || "-"), 115, 83)
  doc.text("Commercial Suivi : " + (client.commercialName || "Mohammed amine"), 115, 89)

  // 4. Financial Calculations Summary Box (4 Perfectly Centered Columns)
  const totalCaTtc = clientOrders.reduce((sum, o) => sum + (parseFloat(o.totalTtc) || 0), 0)
  const totalHt = totalCaTtc / 1.20
  const totalTva = totalCaTtc - totalHt
  const countValidated = clientOrders.filter(o => (o.status || '').toUpperCase() === 'VALIDATED').length

  doc.setFillColor(20, 23, 31)
  doc.roundedRect(14, 98, 182, 22, 3, 3, 'F')

  // Column Center Coordinates:
  // Col 1: 14..59.5 (Center = 36.75)
  // Col 2: 59.5..105 (Center = 82.25)
  // Col 3: 105..150.5 (Center = 127.75)
  // Col 4: 150.5..196 (Center = 173.25)

  // Subtle Column Separators inside Black Box
  doc.setDrawColor(50, 60, 75)
  doc.setLineWidth(0.3)
  doc.line(59.5, 100, 59.5, 118)
  doc.line(105, 100, 105, 118)
  doc.line(150.5, 100, 150.5, 118)

  // Column Headers
  doc.setFontSize(7)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(160, 174, 192)
  doc.text("CA TOTAL (TTC)", 36.75, 105, { align: 'center' })
  doc.text("TOTAL HT (NET)", 82.25, 105, { align: 'center' })
  doc.text("TVA (20%)", 127.75, 105, { align: 'center' })
  doc.text("BONS COMMANDES", 173.25, 105, { align: 'center' })

  // Column Values
  doc.setFontSize(10)
  doc.setFont('helvetica', 'bold')
  
  doc.setTextColor(255, 208, 0)
  doc.text(totalCaTtc.toFixed(2) + " DH", 36.75, 114, { align: 'center' })

  doc.setTextColor(255, 255, 255)
  doc.text(totalHt.toFixed(2) + " DH", 82.25, 114, { align: 'center' })
  doc.text(totalTva.toFixed(2) + " DH", 127.75, 114, { align: 'center' })
  
  doc.setFontSize(9)
  doc.text(`${countValidated} Validés / ${clientOrders.length}`, 173.25, 114, { align: 'center' })

  // 5. Order History Table
  const tableRows = clientOrders.map(o => [
    o.orderNumber || '-',
    o.date || '-',
    o.paymentMethod || 'Chèque',
    o.modeExpedition || 'Transport Bardahl',
    (o.status || 'DRAFT').toUpperCase(),
    (parseFloat(o.totalHt) || 0).toFixed(2) + " DH",
    (parseFloat(o.totalTtc) || 0).toFixed(2) + " DH"
  ])

  doc.autoTable({
    startY: 124,
    head: [['N° Bon', 'Date', 'Paiement', 'Expédition', 'Statut', 'Total HT', 'Total TTC']],
    body: tableRows.length > 0 ? tableRows : [['-', '-', '-', '-', '-', '0.00 DH', '0.00 DH']],
    headStyles: {
      fillColor: [20, 23, 31],
      textColor: [255, 208, 0],
      fontStyle: 'bold',
      fontSize: 8,
      halign: 'center'
    },
    bodyStyles: {
      fontSize: 8,
      textColor: [26, 32, 44],
      halign: 'center'
    },
    alternateRowStyles: {
      fillColor: [247, 250, 252]
    },
    columnStyles: {
      0: { fontStyle: 'bold', halign: 'center' },
      1: { halign: 'center' },
      2: { halign: 'center' },
      3: { halign: 'center' },
      4: { fontStyle: 'bold', halign: 'center' },
      5: { halign: 'right' },
      6: { fontStyle: 'bold', halign: 'right' }
    },
    theme: 'grid'
  })

  // Footer
  let finalY = doc.lastAutoTable.finalY + 12
  if (finalY < 270) {
    doc.setDrawColor(255, 208, 0)
    doc.line(14, 280, 196, 280)
    doc.setFontSize(7)
    doc.setTextColor(113, 128, 150)
    doc.text(BARDAHL_COMPANY_INFO.footerLegal, 105, 285, { align: 'center' })
  }

  const safeFileName = (client.companyName || 'Client').replace(/[^a-zA-Z0-9]/g, '_')
  doc.save(`Releve_CA_Bardahl_${safeFileName}.pdf`)
}

// ─────────────────────────────────────────────────────────────────────────────
// OFFICIAL BARDAHL PORTEFEUILLE CLIENTS PAR REPRÉSENTANT PDF REPORT
// ─────────────────────────────────────────────────────────────────────────────
export function generatePortfolioByCommercialPdf(clients, commercials, targetCommercialId = null) {
  const doc = new jsPDF()

  // 1. Data Preparation & Grouping
  let filteredComms = commercials || []
  if (targetCommercialId) {
    filteredComms = commercials.filter(c => c.id === targetCommercialId || c.dbId === targetCommercialId)
    if (filteredComms.length === 0 && commercials.length > 0) {
      filteredComms = commercials
    }
  }

  // Map each commercial with their associated clients
  const commGroups = filteredComms.map((comm) => {
    const commClients = clients.filter(c =>
      c.commercialDbId === comm.dbId ||
      c.commercialDbId === comm.id ||
      (c.commercialName && c.commercialName.trim().toLowerCase() === (comm.name || '').trim().toLowerCase())
    )
    
    // Code Rep (Initials or Matricule short)
    let codeRep = comm.matricule ? comm.matricule.replace('COMM-', '').replace('COM-', '') : ''
    if (!codeRep) {
      const parts = (comm.name || 'Commercial').split(' ').filter(Boolean)
      codeRep = parts.map(p => p[0].toUpperCase()).join('.') + '.'
    } else if (!codeRep.includes('.')) {
      codeRep += '.'
    }

    return {
      comm,
      codeRep,
      clients: commClients
    }
  })

  // Unassigned clients group (if exporting all and unassigned clients exist)
  if (!targetCommercialId) {
    const assignedIds = new Set()
    commGroups.forEach(g => g.clients.forEach(c => assignedIds.add(c.id)))
    const unassigned = clients.filter(c => !assignedIds.has(c.id))

    if (unassigned.length > 0) {
      commGroups.push({
        comm: { name: 'Membres Non Assignés', matricule: 'N/A' },
        codeRep: 'N/A.',
        clients: unassigned
      })
    }
  }

  const totalClientsActifs = clients.length
  const totalRepresentants = commGroups.length

  // --- PDF Styling Constants ---
  const BANNER_BLUE = [30, 58, 138]        // #1E3A8A Dark Blue Header
  const LIGHT_BG = [241, 245, 249]          // #F1F5F9 Card BG
  const SUBTITLE_BLUE = [147, 197, 253]     // #93C5FD
  const SECTION_HEADER_BG = [224, 242, 254] // Light blue bar #E0F2FE
  const PILL_BLUE = [2, 132, 199]           // Darker blue pill #0284C7

  // --- Top Banner Box (Page 1) ---
  doc.setFillColor(...BANNER_BLUE)
  doc.roundedRect(14, 12, 182, 22, 2, 2, 'F')

  doc.setFont('helvetica', 'bold')
  doc.setFontSize(15)
  doc.setTextColor(255, 255, 255)
  doc.text("PORTFOLIO CLIENTS BARDAHL", 20, 24)

  doc.setFont('helvetica', 'normal')
  doc.setFontSize(9)
  doc.setTextColor(...SUBTITLE_BLUE)
  doc.text("État consolidé des comptes clients par représentant commercial", 20, 30)

  // 3 KPI Summary Cards Box (Page 1)
  const cardWidth = 58
  const cardGap = 4
  const startX = 14
  const startY = 38
  const cardHeight = 18

  // Card 1: Total Clients
  doc.setFillColor(...LIGHT_BG)
  doc.setDrawColor(203, 213, 225)
  doc.roundedRect(startX, startY, cardWidth, cardHeight, 2, 2, 'FD')
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(13)
  doc.setTextColor(15, 23, 42)
  doc.text(totalClientsActifs.toLocaleString('fr-FR'), startX + cardWidth / 2, startY + 9, { align: 'center' })
  doc.setFontSize(7)
  doc.setTextColor(100, 116, 139)
  doc.text("TOTAL CLIENTS ACTIFS", startX + cardWidth / 2, startY + 14.5, { align: 'center' })

  // Card 2: Représentants
  const c2X = startX + cardWidth + cardGap
  doc.setFillColor(...LIGHT_BG)
  doc.roundedRect(c2X, startY, cardWidth, cardHeight, 2, 2, 'FD')
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(13)
  doc.setTextColor(15, 23, 42)
  doc.text(String(totalRepresentants), c2X + cardWidth / 2, startY + 9, { align: 'center' })
  doc.setFontSize(7)
  doc.setTextColor(100, 116, 139)
  doc.text("REPRÉSENTANTS", c2X + cardWidth / 2, startY + 14.5, { align: 'center' })

  // Card 3: Feuilles Exportées
  const c3X = c2X + cardWidth + cardGap
  doc.setFillColor(...LIGHT_BG)
  doc.roundedRect(c3X, startY, cardWidth, cardHeight, 2, 2, 'FD')
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(13)
  doc.setTextColor(15, 23, 42)
  doc.text(String(totalRepresentants), c3X + cardWidth / 2, startY + 9, { align: 'center' })
  doc.setFontSize(7)
  doc.setTextColor(100, 116, 139)
  doc.text("FEUILLES EXPORTÉES", c3X + cardWidth / 2, startY + 14.5, { align: 'center' })

  // Section 1 Title: Synthèse par Représentant
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(11)
  doc.setTextColor(15, 23, 42)
  doc.text("Synthèse par Représentant", 14, 63)

  // Summary Table
  const summaryRows = commGroups.map((g, idx) => {
    const part = totalClientsActifs > 0 ? ((g.clients.length / totalClientsActifs) * 100).toFixed(1) + ' %' : '0.0 %'
    return [
      idx + 1,
      (g.comm.name || 'COMMERCIAL').toUpperCase(),
      g.codeRep,
      g.clients.length.toLocaleString('fr-FR'),
      part
    ]
  })

  // Add Total Row
  summaryRows.push([
    '',
    'TOTAL GÉNÉRAL',
    '',
    totalClientsActifs.toLocaleString('fr-FR'),
    '100.0 %'
  ])

  doc.autoTable({
    startY: 67,
    head: [['#', 'REPRÉSENTANT', 'CODE REP.', 'NOMBRE DE CLIENTS', 'PART (%)']],
    body: summaryRows,
    headStyles: {
      fillColor: [30, 41, 59],
      textColor: [255, 255, 255],
      fontStyle: 'bold',
      fontSize: 8,
      halign: 'left'
    },
    bodyStyles: {
      fontSize: 8,
      textColor: [30, 41, 59]
    },
    columnStyles: {
      0: { halign: 'left', cellWidth: 12 },
      1: { fontStyle: 'bold', halign: 'left' },
      2: { halign: 'center', cellWidth: 28 },
      3: { fontStyle: 'bold', halign: 'right', cellWidth: 40 },
      4: { halign: 'right', cellWidth: 30 }
    },
    alternateRowStyles: {
      fillColor: [248, 250, 252]
    },
    theme: 'grid',
    didParseCell: function(data) {
      if (data.row.index === summaryRows.length - 1) {
        data.cell.styles.fontStyle = 'bold'
        data.cell.styles.fillColor = [241, 245, 249]
      }
    }
  })

  let currentY = doc.lastAutoTable.finalY + 12

  // --- Section 2: Detailed Client Tables for Each Commercial ---
  commGroups.forEach((g) => {
    if (currentY > 230) {
      doc.addPage()
      currentY = 16
    }

    // Commercial Section Banner (#E0F2FE)
    doc.setFillColor(...SECTION_HEADER_BG)
    doc.roundedRect(14, currentY, 182, 10, 1.5, 1.5, 'F')

    // Commercial Name (Left)
    doc.setFont('helvetica', 'bold')
    doc.setFontSize(10)
    doc.setTextColor(3, 105, 161)
    doc.text((g.comm.name || 'COMMERCIAL').toUpperCase(), 18, currentY + 6.8)

    // Pill Badge (Right) (e.g. 127 clients (Code: A.O))
    const pillText = `${g.clients.length} client${g.clients.length > 1 ? 's' : ''} (Code: ${g.codeRep})`
    doc.setFontSize(8)
    doc.setFont('helvetica', 'bold')
    const textWidth = doc.getTextWidth(pillText)
    const pillWidth = textWidth + 10
    const pillX = 192 - pillWidth

    doc.setFillColor(...PILL_BLUE)
    doc.roundedRect(pillX, currentY + 2, pillWidth, 6, 3, 3, 'F')
    doc.setTextColor(255, 255, 255)
    doc.text(pillText, pillX + 5, currentY + 6.2)

    currentY += 13

    // Client Rows for this Commercial
    const clientRows = g.clients.map((c, idx) => {
      const code = c.codeClient || `CL${String(idx + 1).padStart(5, '0')}`
      return [
        idx + 1,
        code,
        (c.companyName || '-').toUpperCase(),
        (c.city || '-').toUpperCase(),
        (c.region || '-').toUpperCase()
      ]
    })

    doc.autoTable({
      startY: currentY,
      head: [['#', 'CODE', 'INTITULÉ CLIENT', 'VILLE', 'RÉGION']],
      body: clientRows.length > 0 ? clientRows : [['-', '-', 'AUCUN CLIENT ASSIGNÉ', '-', '-']],
      headStyles: {
        fillColor: [241, 245, 249],
        textColor: [51, 65, 85],
        fontStyle: 'bold',
        fontSize: 7.5,
        halign: 'left'
      },
      bodyStyles: {
        fontSize: 7.5,
        textColor: [30, 41, 59]
      },
      columnStyles: {
        0: { cellWidth: 10, halign: 'left' },
        1: { cellWidth: 28, fontStyle: 'bold', halign: 'left' },
        2: { fontStyle: 'bold', halign: 'left' },
        3: { cellWidth: 40, halign: 'left' },
        4: { cellWidth: 50, halign: 'left' }
      },
      alternateRowStyles: {
        fillColor: [248, 250, 252]
      },
      theme: 'grid',
      margin: { left: 14, right: 14 }
    })

    currentY = doc.lastAutoTable.finalY + 10
  })

  // --- Header and Footer Loop for All Pages ---
  const totalPages = doc.internal.getNumberOfPages()

  for (let i = 1; i <= totalPages; i++) {
    doc.setPage(i)

    // Top Header (on all pages)
    doc.setFont('helvetica', 'normal')
    doc.setFontSize(8)
    doc.setTextColor(100, 116, 139)
    doc.text("BARDAHL — Portefeuille Clients", 14, 8)
    doc.text("Par Représentant", 196, 8, { align: 'right' })

    // Bottom Footer (on all pages)
    doc.setDrawColor(226, 232, 240)
    doc.setLineWidth(0.5)
    doc.line(14, 284, 196, 284)

    doc.setFontSize(7.5)
    doc.setTextColor(148, 163, 184)
    doc.text("Document généré automatiquement", 14, 289)
    doc.text(`Page ${i} / ${totalPages}`, 196, 289, { align: 'right' })
  }

  const fileName = targetCommercialId
    ? `Portefeuille_Clients_Bardahl_${(filteredComms[0]?.name || 'Commercial').replace(/[^a-zA-Z0-9]/g, '_')}.pdf`
    : `Portefeuille_Clients_Bardahl_Par_Representant.pdf`

  doc.save(fileName)
}

export function generateStockReportPdf(movements, filterLabel = 'Global') {
  const doc = new jsPDF()

  // Top Accent Bar
  doc.setFillColor(255, 208, 0)
  doc.rect(0, 0, 210, 5, 'F')

  // Logo
  try {
    doc.addImage(BARDAHL_LOGO_BASE64, 'PNG', 14, 8, 48, 30)
  } catch (e) {
    // fallback
  }

  // Header Titles
  doc.setFontSize(14)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(13, 15, 18)
  doc.text("DIRECTION BARDAHL — RAPPORT DE STOCK", 196, 14, { align: 'right' })

  doc.setFontSize(9)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(100, 116, 139)
  doc.text("Journal des Mouvements & Consommation Promotions", 196, 20, { align: 'right' })
  doc.text(`Filtre sélectionné : ${filterLabel}`, 196, 25, { align: 'right' })
  doc.text(`Date d'édition : ${new Date().toLocaleDateString('fr-FR')} ${new Date().toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })}`, 196, 30, { align: 'right' })

  doc.setDrawColor(226, 232, 240)
  doc.setLineWidth(0.5)
  doc.line(14, 40, 196, 40)

  // Movements Table
  const tableRows = movements.map(m => [
    m.date || '',
    m.orderNumber || '-',
    m.typeLabel || '',
    m.reference || '',
    m.productName || '',
    `${m.cartons} ctn (${m.units} un.)`,
    m.promoName || 'Standard',
    `${m.remainingStock} un.`
  ])

  doc.autoTable({
    startY: 44,
    head: [['Date', 'N° Bon', 'Mouvement', 'Réf.', 'Désignation', 'Quantité', 'Offre Promotionnelle', 'Stock Restant']],
    body: tableRows,
    headStyles: {
      fillColor: [20, 23, 31],
      textColor: [255, 208, 0],
      fontStyle: 'bold',
      fontSize: 8
    },
    styles: {
      fontSize: 7.5,
      cellPadding: 2.5,
      textColor: [30, 41, 59]
    },
    columnStyles: {
      0: { cellWidth: 18 },
      1: { cellWidth: 22 },
      2: { cellWidth: 24, fontStyle: 'bold' },
      3: { cellWidth: 16, fontStyle: 'bold' },
      4: { cellWidth: 'auto' },
      5: { cellWidth: 26, halign: 'center' },
      6: { cellWidth: 32 },
      7: { cellWidth: 22, halign: 'right', fontStyle: 'bold' }
    },
    alternateRowStyles: {
      fillColor: [248, 250, 252]
    },
    theme: 'grid',
    margin: { left: 14, right: 14 }
  })

  // Page Numbers Footer
  const totalPages = doc.internal.getNumberOfPages()
  for (let i = 1; i <= totalPages; i++) {
    doc.setPage(i)
    doc.setFontSize(7.5)
    doc.setTextColor(148, 163, 184)
    doc.text("Direction Bardahl Maroc — Confidentialité Restreinte", 14, 289)
    doc.text(`Page ${i} / ${totalPages}`, 196, 289, { align: 'right' })
  }

  const cleanFilter = (filterLabel || 'Global').replace(/[^a-zA-Z0-9_-]/g, '_').substring(0, 25)
  doc.save(`Rapport_Mouvements_Stock_Bardahl_${cleanFilter}.pdf`)
}


/**
 * Render a professional Bardahl Quotation / Devis page
 */
export function renderDevisPage(doc, devis) {
  // 1. Top Header Bar & Official Bardahl Logo
  doc.setFillColor(255, 208, 0)
  doc.rect(0, 0, 210, 5, 'F')

  // Draw Official Bardahl Logo Image
  try {
    doc.addImage(BARDAHL_LOGO_BASE64, 'PNG', 14, 8, 52, 32)
  } catch (e) {
    console.error("Error drawing logo base64:", e)
  }

  // Top Far-Right Aligned Official Company Registration
  doc.setFontSize(13)
  doc.setFont('helvetica', 'bold')
  doc.setTextColor(13, 15, 18)
  doc.text(BARDAHL_COMPANY_INFO.name, 196, 13, { align: 'right' })

  doc.setFontSize(6.8)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(50, 50, 50)
  doc.text(BARDAHL_COMPANY_INFO.capital, 196, 17.5, { align: 'right' })
  doc.text(BARDAHL_COMPANY_INFO.address, 196, 21.5, { align: 'right' })
  doc.text("Tél. : " + BARDAHL_COMPANY_INFO.phones, 196, 25.5, { align: 'right' })
  doc.text("Email : " + BARDAHL_COMPANY_INFO.email + " - Site web : " + BARDAHL_COMPANY_INFO.website, 196, 29.5, { align: 'right' })
  doc.text("R.C. : " + BARDAHL_COMPANY_INFO.rc + " - T.P. : " + BARDAHL_COMPANY_INFO.tp + " - I.F. : " + BARDAHL_COMPANY_INFO.if, 196, 33.5, { align: 'right' })
  doc.text("C.N.S.S. : " + BARDAHL_COMPANY_INFO.cnss + " - ICE : " + BARDAHL_COMPANY_INFO.ice, 196, 37.5, { align: 'right' })

  // Golden Divider Bar
  doc.setDrawColor(255, 208, 0)
  doc.setLineWidth(1.2)
  doc.line(14, 41, 196, 41)

  // 2. Document Title Box (Devis)
  doc.setFillColor(20, 23, 31)
  doc.roundedRect(14, 48, 182, 12, 2, 2, 'F')
  doc.setTextColor(255, 208, 0)
  doc.setFontSize(11)
  doc.setFont('helvetica', 'bold')
  doc.text("DEVIS ESTIMATIF N° : " + (devis.devisNumber || "DEV-10/26-0001"), 18, 56)

  doc.setTextColor(255, 255, 255)
  doc.setFontSize(9)
  doc.setFont('helvetica', 'normal')
  const valText = devis.validityDate ? " (Valide jusqu'au " + devis.validityDate + ")" : " (Valable 30 jours)"
  doc.text("Casablanca, le : " + (devis.date || new Date().toISOString().substring(0, 10)) + valText, 192, 56, { align: 'right' })

  // 3. Client & Commercial & Mode Expédition Box
  doc.setFillColor(248, 249, 250)
  doc.setDrawColor(226, 232, 240)
  doc.roundedRect(14, 64, 182, 34, 3, 3, 'FD')

  doc.setTextColor(13, 15, 18)
  doc.setFontSize(9.5)
  doc.setFont('helvetica', 'bold')
  doc.text("INFORMATIONS CLIENT", 18, 71)
  doc.text("MODALITÉS DU DEVIS", 115, 71)

  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(74, 85, 104)
  doc.text("Raison Sociale : " + (devis.clientName || "-"), 18, 77)
  doc.text("Commercial Responsable : " + (devis.commercialName || "Direction Bardahl"), 18, 83)
  doc.text("Code I.C.E. Client : " + (devis.clientIce || "-"), 18, 89)
  doc.text("Ville : " + (devis.clientCity || "-"), 18, 95)

  const devisStatusLabels = {
    EN_ATTENTE: 'En Attente',
    VALIDE: 'Validé',
    VALIDATED: 'Validé',
    CONVERTI: 'Converti',
    EXPIRE: 'Expiré'
  }
  const formattedDevisStatus = devisStatusLabels[String(devis.status || 'EN_ATTENTE').toUpperCase()] || devis.status || 'En Attente'

  doc.text("Mode de Paiement : " + (devis.paymentMethod || "Chèque"), 115, 77)
  doc.text("Mode d'Expédition : " + (devis.modeExpedition || "Transport Bardahl"), 115, 83)
  doc.text("Statut Devis : " + formattedDevisStatus, 115, 89)

  // 4. Products Table (Harmonized with Order PDF: includes Gratuité & Gifts)
  let itemsList = (devis.items && devis.items.length > 0) ? devis.items : []
  const isPureGiftRow = (i) => {
    const q = parseInt(i.qty !== undefined ? i.qty : (i.quantity || 0), 10)
    const p = parseFloat(i.priceTtc !== undefined ? i.priceTtc : (i.unitPriceTtc || 0))
    const g = parseInt(i.qtyGratuit !== undefined ? i.qtyGratuit : (i.freeQuantity || 0), 10)
    const tag = String(i.promoTag || '')
    return (q === 0 || p === 0 || tag.includes('Offert') || tag.includes('Cadeau')) && g > 0
  }
  const purchasedList = itemsList.filter(i => !isPureGiftRow(i))
  const giftOnlyList = itemsList.filter(i => isPureGiftRow(i))
  const orderedList = [...purchasedList, ...giftOnlyList]

  const rows = orderedList.map(i => {
    const ref = i.reference || i.productReference || i.code || '-'
    const isPureGift = isPureGiftRow(i)
    const rawName = i.productName || i.name || 'Article Bardahl'
    const name = isPureGift && i.promoTag ? `${rawName}\n(${i.promoTag})` : rawName
    let qty = parseInt(i.qty !== undefined ? i.qty : (i.quantity || 0), 10)
    const qtyGratuit = parseInt(i.qtyGratuit !== undefined ? i.qtyGratuit : (i.freeQuantity || 0), 10)
    const cartonUnits = parseInt(i.unitsPerCarton || i.unitsPerBox || 1, 10) || 1
    const cartons = Math.floor(qty / cartonUnits)
    let puTtc = parseFloat(i.priceTtc !== undefined ? i.priceTtc : (i.unitPriceTtc || 0))
    const remise = parseFloat(i.remisePercent !== undefined && i.remisePercent !== '' ? i.remisePercent : (i.remise || i.discountPercentage || 0))

    if (isPureGift) {
      qty = 0
      puTtc = 0
    }

    const colDisplay = qty.toString()
    const gratuitText = qtyGratuit > 0 ? `+${qtyGratuit} Offert` : '-'
    const puNetTtc = isPureGift ? 0 : (puTtc * (1 - remise / 100))
    const lineTotal = puNetTtc * qty

    return [
      ref,
      name,
      colDisplay,
      gratuitText,
      puTtc.toFixed(2) + " DH",
      isPureGift ? '-' : (remise > 0 ? `${remise}%` : '-'),
      puNetTtc.toFixed(2) + " DH",
      lineTotal.toFixed(2) + " DH"
    ]
  })

  doc.autoTable({
    startY: 102,
    head: [['Réf.', 'Désignation', 'Qté', 'Gratuité', 'P.U. TTC', 'Remise', 'P.U. Net TTC', 'Total Net TTC']],
    body: rows,
    theme: 'grid',
    headStyles: {
      fillColor: [20, 23, 31],
      textColor: [255, 208, 0],
      fontStyle: 'bold',
      fontSize: 7.5,
      halign: 'left'
    },
    styles: {
      fontSize: 7.5,
      textColor: [26, 32, 44],
      cellPadding: 2.2
    },
    columnStyles: {
      0: { cellWidth: 18, fontStyle: 'bold' },
      1: { cellWidth: 'auto' },
      2: { cellWidth: 12, halign: 'center' },
      3: { cellWidth: 17, halign: 'center', fontStyle: 'bold' },
      4: { cellWidth: 20, halign: 'right' },
      5: { cellWidth: 13, halign: 'center' },
      6: { cellWidth: 22, halign: 'right' },
      7: { cellWidth: 24, halign: 'right', fontStyle: 'bold' }
    },
    didParseCell: function (data) {
      if (data.section === 'body' && orderedList[data.row.index] && isPureGiftRow(orderedList[data.row.index])) {
        data.cell.styles.fillColor = [236, 253, 245]
        if (data.column.index === 3 || data.column.index === 7) {
          data.cell.styles.textColor = [22, 163, 74]
        }
      }
    },
    margin: { left: 14, right: 14 }
  })

  let finalY = doc.lastAutoTable.finalY + 6

  // Promo & Remarques box if present
  const hasRemarque = devis.remarque && devis.remarque.trim()
  const hasAppliedPromos = Array.isArray(devis.appliedPromotions) && devis.appliedPromotions.length > 0
  if (hasRemarque || hasAppliedPromos) {
    const notes = []
    if (hasAppliedPromos) {
      devis.appliedPromotions.forEach(ap => {
        const parts = []
        if (ap.discountPercent > 0) parts.push(`Remise: ${ap.discountPercent}%`)
        if (ap.giftSummary) parts.push(ap.giftSummary)
        if (ap.voucherAmount > 0) parts.push(`Bon: -${parseFloat(ap.voucherAmount).toFixed(2)} DH`)
        notes.push(`OFFRE : ${ap.name}${parts.length > 0 ? ' (' + parts.join(', ') + ')' : ''}`)
      })
    }
    if (hasRemarque) {
      notes.push(`REMARQUES : ${devis.remarque.trim()}`)
    }
    const wrapped = doc.splitTextToSize(notes.join(' | '), 174)
    const noteBoxHeight = Math.max(11, wrapped.length * 4.5 + 5)
    if (finalY + noteBoxHeight + 44 > 275) {
      doc.addPage()
      finalY = 20
    }
    doc.setFillColor(254, 252, 243)
    doc.setDrawColor(255, 208, 0)
    doc.roundedRect(14, finalY, 182, noteBoxHeight, 2, 2, 'FD')
    doc.setFontSize(7.5)
    doc.setFont('helvetica', 'bold')
    doc.setTextColor(30, 41, 59)
    doc.text(wrapped, 18, finalY + 5)
    finalY += noteBoxHeight + 4
  }

  // 5. Financial Summary Box (Harmonisé Web & Mobile — Devis & Bon de Commande)
  const totalTtc = parseFloat(devis.totalTtc || 0)
  const totalHt = parseFloat(devis.totalHt || (totalTtc / 1.20))
  const totalTva = parseFloat(devis.totalTva || (totalTtc - totalHt))
  const totalDiscount = parseFloat(devis.totalDiscount || 0)
  const voucherDiscount = parseFloat(devis.voucherDiscount || 0)
  const totalFreeUnits = orderedList.reduce((sum, i) => sum + parseInt(i.qtyGratuit !== undefined ? i.qtyGratuit : (i.freeQuantity || 0), 10), 0)

  const summaryBoxHeight = 32 + (totalFreeUnits > 0 ? 6 : 0) + (totalDiscount > 0 ? 6 : 0) + (voucherDiscount > 0 ? 6 : 0)

  if (finalY > 230) {
    doc.addPage()
    finalY = 20
  }

  doc.setFillColor(248, 249, 250)
  doc.setDrawColor(203, 213, 224)
  doc.roundedRect(118, finalY, 78, summaryBoxHeight, 3, 3, 'FD')

  let rowY = finalY + 7
  doc.setFontSize(8.5)
  doc.setFont('helvetica', 'normal')
  doc.setTextColor(45, 55, 72)

  doc.text("Montant H.T. :", 123, rowY)
  doc.text(totalHt.toFixed(2) + " DH", 191, rowY, { align: 'right' })

  if (totalFreeUnits > 0) {
    rowY += 6
    doc.setTextColor(56, 142, 60)
    doc.setFont('helvetica', 'bold')
    doc.text("Articles Offerts :", 123, rowY)
    doc.text(`+${totalFreeUnits} U (0.00 DH)`, 191, rowY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  if (totalDiscount > 0) {
    rowY += 6
    doc.setTextColor(229, 57, 53)
    doc.setFont('helvetica', 'bold')
    doc.text("Remise Accordée :", 123, rowY)
    doc.text("-" + totalDiscount.toFixed(2) + " DH", 191, rowY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  if (voucherDiscount > 0) {
    rowY += 6
    doc.setTextColor(230, 81, 0)
    doc.setFont('helvetica', 'bold')
    doc.text("Bon d'Achat :", 123, rowY)
    doc.text("-" + voucherDiscount.toFixed(2) + " DH", 191, rowY, { align: 'right' })
    doc.setFont('helvetica', 'normal')
    doc.setTextColor(45, 55, 72)
  }

  rowY += 6
  doc.text("TVA (20%) :", 123, rowY)
  doc.text(totalTva.toFixed(2) + " DH", 191, rowY, { align: 'right' })

  rowY += 5
  doc.setFillColor(255, 208, 0)
  doc.roundedRect(121, rowY, 72, 9, 2, 2, 'F')
  doc.setFont('helvetica', 'bold')
  doc.setFontSize(10)
  doc.setTextColor(13, 15, 18)
  doc.text("TOTAL NET TTC :", 124, rowY + 6.5)
  doc.text(totalTtc.toFixed(2) + " DH", 190, rowY + 6.5, { align: 'right' })

  // Notes & Signatures Box
  const sigY = finalY + summaryBoxHeight + 6
  if (sigY < 240) {
    doc.setFontSize(8)
    doc.setFont('helvetica', 'italic')
    doc.setTextColor(100, 100, 100)
    doc.text("Validité de l'offre : 30 jours à dater de l'émission. Pour accord, veuillez retourner ce document signé et tamponné.", 14, sigY)

    doc.setFillColor(248, 249, 250)
    doc.setDrawColor(200, 200, 200)
    doc.rect(14, sigY + 6, 80, 24, 'FD')
    doc.rect(116, sigY + 6, 80, 24, 'FD')

    doc.setFontSize(8)
    doc.setFont('helvetica', 'bold')
    doc.setTextColor(50, 50, 50)
    doc.text("Cachet & Signature Client (Bon pour accord)", 16, sigY + 12)
    doc.text("Direction Commerciale Bardahl Maroc", 118, sigY + 12)
  }

  // Footer
  doc.setDrawColor(255, 208, 0)
  doc.line(14, 280, 196, 280)
  doc.setFontSize(7)
  doc.setTextColor(113, 128, 150)
  doc.text(BARDAHL_COMPANY_INFO.footerLegal, 105, 285, { align: 'center' })
}

export function generateDevisPdf(devis) {
  const doc = new jsPDF()
  renderDevisPage(doc, devis)
  doc.save(`${devis.devisNumber || 'Devis_Bardahl'}.pdf`)
}
