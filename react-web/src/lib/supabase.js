import { createClient } from '@supabase/supabase-js'

const SUPABASE_URL = 'https://uoknnkrphtlsmvrdkeov.supabase.co'
const SERVICE_ROLE_KEY = 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InVva25ua3JwaHRsc212cmRrZW92Iiwicm9sZSI6InNlcnZpY2Vfcm9sZSIsImlhdCI6MTc4NTg3ODA2OCwiZXhwIjoyMTAxNDU0MDY4fQ.iN0xqCHWT_ZeqUAIuxwgJ0_AsVmKLPgVlj87mc3YX4s'

export const supabase = createClient(SUPABASE_URL, SERVICE_ROLE_KEY)

// ─────────────────────────────────────────────────────────────────────────────
// VERIFIED SUPABASE TABLE SCHEMAS (discovered via service_role):
//
// commercials: id, user_id, matricule, city,
//              target_monthly_sales, current_month_sales, total_orders_count
//
// clients: id, commercial_id, company_name, ice, rc, if_code, patente,
//          address, city, phone, email, gps_latitude, gps_longitude,
//          client_type('garage'|'station'|'fleet'), is_active
//
// orders: id, order_number, commercial_id, client_id, order_date, status,
//         total_ht, total_discount, total_tva, total_ttc,
//         signature_url, observations, is_synced, offline_created_at
// ─────────────────────────────────────────────────────────────────────────────

// ─── AUTH USERS (via auth.users) ─────────────────────────────────────────────

export async function dbCreateAuthUser(email, password, metadata = {}) {
  // Create auth user via admin API
  const { data, error } = await supabase.auth.admin.createUser({
    email,
    password,
    email_confirm: true,
    user_metadata: metadata,
  })
  if (error) { console.error('dbCreateAuthUser:', error.message); return null }
  return data.user
}

// ─── COMMERCIALS ─────────────────────────────────────────────────────────────

export async function dbGetCommercials() {
  const { data, error } = await supabase
    .from('commercials')
    .select('*')
    .order('created_at', { ascending: true })
  if (error) { console.error('dbGetCommercials:', error.message); return [] }
  return data || []
}

export async function dbAddCommercial(c) {
  const payload = {
    matricule: c.matricule || 'COM-000',
    city: c.city || 'Casablanca',
    target_monthly_sales: parseFloat(c.target) || 150000,
    current_month_sales: parseFloat(c.current) || 0,
    total_orders_count: 0,
    name: c.name || '',
    email: c.email || '',
    password: c.password || '123456',
    phone: c.phone || '',
  }

  const { data, error } = await supabase.from('commercials').insert([payload]).select().single()
  if (error) { console.error('dbAddCommercial:', error.message); return null }
  return data
}

export async function dbUpdateCommercial(c) {
  const payload = {
    matricule: c.matricule,
    city: c.city,
    target_monthly_sales: parseFloat(c.target) || 150000,
    current_month_sales: parseFloat(c.current) || 0,
    name: c.name || '',
    email: c.email || '',
    password: c.password || '123456',
    phone: c.phone || '',
  }

  const { data, error } = await supabase.from('commercials').update(payload).eq('id', c.id).select().single()
  if (error) { console.error('dbUpdateCommercial:', error.message); return null }
  return data
}

export async function dbDeleteCommercial(id) {
  try {
    // 1. Detach clients assigned to this commercial to prevent foreign key errors
    await supabase.from('clients').update({ commercial_id: null }).eq('commercial_id', id)
    // 2. Detach orders assigned to this commercial
    await supabase.from('orders').update({ commercial_id: null }).eq('commercial_id', id)
    // 3. Delete commercial from commercials table
    const { error } = await supabase.from('commercials').delete().eq('id', id)
    if (error) {
      console.error('dbDeleteCommercial:', error.message)
      return false
    }
    return true
  } catch (err) {
    console.error('dbDeleteCommercial exception:', err)
    return false
  }
}

// ─── CLIENTS ─────────────────────────────────────────────────────────────────

export async function dbGetClients() {
  const allClients = []
  const pageSize = 1000
  let page = 0
  let hasMore = true

  while (hasMore) {
    const from = page * pageSize
    const to = from + pageSize - 1
    const { data, error } = await supabase
      .from('clients')
      .select('*')
      .order('created_at', { ascending: true })
      .order('id', { ascending: true })
      .range(from, to)

    if (error) {
      console.error('dbGetClients error:', error.message)
      break
    }

    if (data && data.length > 0) {
      allClients.push(...data)
      if (data.length < pageSize) {
        hasMore = false
      } else {
        page++
      }
    } else {
      hasMore = false
    }
  }

  return allClients
}

export async function dbAddClient(c) {
  const typeMapToDb = {
    'Grossiste': 'gros',
    'Revendeur': 'station',
    'Particulier': 'detail',
    'Grand compte': 'flotte',
    'gros': 'gros',
    'station': 'station',
    'detail': 'detail',
    'flotte': 'flotte',
    'Garage': 'garage',
    'garage': 'garage',
    'Station': 'station',
    'Flotte': 'flotte'
  }
  const cleanIce = (c.ice && c.ice.trim()) ? c.ice.trim() : (c.codeClient ? '0015' + c.codeClient.replace(/\D/g, '').padStart(5, '0') + '000001' : '0015' + Date.now().toString().slice(-9))

  const insertData = {
    commercial_id: c.commercialDbId || null,
    company_name: c.companyName || 'Client Bardahl',
    ice: cleanIce,
    rc: c.rc || '',
    if_code: c.codeClient || '',
    patente: c.region || '',
    address: c.address || c.city || 'Casablanca, Maroc',
    city: c.city || 'Casablanca',
    phone: c.phone || '+212 5 22 00 00 00',
    email: c.clientEmail || '',
    client_type: typeMapToDb[c.type] || 'gros',
    is_active: true,
  }

  const { data, error } = await supabase.from('clients').insert([insertData]).select().single()
  if (error) { console.error('dbAddClient error:', error.message); return null }
  return data
}

export async function dbUpdateClient(c) {
  const typeMapToDb = {
    'Grossiste': 'gros',
    'Revendeur': 'station',
    'Particulier': 'detail',
    'Grand compte': 'flotte',
    'gros': 'gros',
    'station': 'station',
    'detail': 'detail',
    'flotte': 'flotte',
    'Garage': 'garage',
    'garage': 'garage',
    'Station': 'station',
    'Flotte': 'flotte'
  }

  const targetId = c.dbId || c.id
  const cleanIce = (c.ice && c.ice.trim()) ? c.ice.trim() : (c.codeClient ? '0015' + c.codeClient.replace(/\D/g, '').padStart(5, '0') + '000001' : '001500000000000')

  const updateData = {
    commercial_id: c.commercialDbId || null,
    company_name: c.companyName || 'Client Bardahl',
    ice: cleanIce,
    rc: c.rc || '',
    if_code: c.codeClient || '',
    patente: c.region || '',
    address: c.address || c.city || 'Casablanca, Maroc',
    city: c.city || 'Casablanca',
    phone: c.phone || '+212 5 22 00 00 00',
    email: c.clientEmail || '',
    client_type: typeMapToDb[c.type] || 'gros',
    updated_at: new Date().toISOString()
  }

  const { data, error } = await supabase
    .from('clients')
    .update(updateData)
    .eq('id', targetId)
    .select()
    .single()

  if (error) {
    console.error('dbUpdateClient error:', error.message, error.details)
    // If update failed because record didn't exist in Supabase yet, attempt insert fallback
    const { data: inserted, error: insertError } = await supabase
      .from('clients')
      .insert([{ id: (targetId && targetId.includes('-')) ? targetId : undefined, ...updateData }])
      .select()
      .single()

    if (insertError) {
      console.error('dbUpdateClient Insert Fallback error:', insertError.message)
      return null
    }
    return inserted
  }

  return data
}

export async function dbDeleteClient(id) {
  const { error } = await supabase.from('clients').delete().eq('id', id)
  if (error) { console.error('dbDeleteClient:', error.message); return false }
  return true
}

// ─── ORDERS ──────────────────────────────────────────────────────────────────

export async function dbGetOrders() {
  const { data, error } = await supabase
    .from('orders')
    .select(`
      *,
      commercial:commercial_id(id, matricule, city),
      client:client_id(id, company_name, city, phone)
    `)
    .order('created_at', { ascending: false })
  if (error) {
    const { data: d2, error: e2 } = await supabase.from('orders').select('*').order('created_at', { ascending: false })
    if (e2) { console.error('dbGetOrders:', e2.message); return [] }
    return d2 || []
  }
  return data || []
}

export async function dbGetNextOrderNumber() {
  const now = new Date()
  const mm = String(now.getMonth() + 1).padStart(2, '0')
  const yy = String(now.getFullYear()).slice(-2)
  const prefix = `BC-${mm}/${yy}-`
  let maxSeq = 0
  try {
    const { data } = await supabase
      .from('orders')
      .select('order_number')
      .ilike('order_number', `${prefix}%`)
    ;(data || []).forEach(r => {
      const num = String(r.order_number || '')
      if (num.startsWith(prefix)) {
        const seq = parseInt(num.slice(prefix.length), 10)
        if (!isNaN(seq) && seq > maxSeq) maxSeq = seq
      }
    })
  } catch (e) {
    console.warn('dbGetNextOrderNumber notice:', e)
  }
  return `${prefix}${String(maxSeq + 1).padStart(4, '0')}`
}

export async function dbAddOrder(o) {
  const statusMap = { 
    VALIDATED: 'validated', 
    EN_ATTENTE: 'draft', 
    DRAFT: 'draft', 
    SENT: 'sent', 
    DELIVERED: 'delivered', 
    CANCELLED: 'cancelled' 
  }
  const dbStatus = statusMap[(o.status || 'DRAFT').toUpperCase()] || 'draft'

  // Pack items and full order metadata into observations JSON
  const observationsPayload = JSON.stringify({
    items: o.items || [],
    paymentMethod: o.paymentMethod || 'Chèque',
    modeExpedition: o.modeExpedition || 'Transport Bardahl',
    remarque: o.remarque || '',
    promoNote: o.promoNote || '',
    remisePercent: o.remisePercent || 0,
    remiseMontant: o.remiseMontant || 0,
    voucherDiscount: o.voucherDiscount || 0,
    avoirDeduction: parseFloat(o.avoirDeduction) || 0,
    avoirOrderNumber: o.avoirOrderNumber || '',
    totalFreeItems: parseInt(o.totalFreeItems, 10) || 0,
    selectedPromoId: o.selectedPromoId || 'AUTO',
    appliedPromotions: o.appliedPromotions || [],
    hasAnormalPrice: !!o.hasAnormalPrice,
    commercialName: o.commercialName || '',
    commercialEmail: o.commercialEmail || '',
    clientName: o.clientName || '',
    clientIce: o.clientIce || '',
    clientCity: o.clientCity || '',
    clientPhone: o.clientPhone || '',
  })

  // 15-NEW-01: Toujours vérifier la numérotation globale en base (tous commerciaux confondus) + retry en cas de création simultanée
  let candidateNumber = o.orderNumber
  try {
    const globalNext = await dbGetNextOrderNumber()
    if (!candidateNumber) {
      candidateNumber = globalNext
    } else {
      const { data: existing } = await supabase
        .from('orders')
        .select('id')
        .eq('order_number', candidateNumber)
        .limit(1)
      if (existing && existing.length > 0) {
        candidateNumber = globalNext
      }
    }
  } catch (e) {
    if (!candidateNumber) candidateNumber = 'BC-' + String(new Date().getMonth() + 1).padStart(2, '0') + '/' + String(new Date().getFullYear()).slice(-2) + '-0001'
  }

  for (let attempt = 0; attempt < 4; attempt++) {
    const { data, error } = await supabase.from('orders').insert([{
      commercial_id: o.commercialDbId,
      client_id: o.clientDbId,
      order_number: candidateNumber,
      order_date: o.date || new Date().toISOString(),
      status: dbStatus,
      total_ht: parseFloat(o.totalHt) || 0,
      total_discount: parseFloat(o.totalDiscount) || 0,
      total_tva: parseFloat(o.totalTva) || 0,
      total_ttc: parseFloat(o.totalTtc) || 0,
      observations: observationsPayload,
      is_synced: true,
    }]).select().single()

    if (!error && data) return data

    // Si doublon (23505) ou conflit simultané, incrémenter et réessayer
    if (error && (error.code === '23505' || String(error.message || '').toLowerCase().includes('duplicate'))) {
      candidateNumber = await dbGetNextOrderNumber()
      const parts = candidateNumber.split('-')
      const lastSeq = parseInt(parts[parts.length - 1], 10) || 1
      candidateNumber = `${parts.slice(0, -1).join('-')}-${String(lastSeq + attempt).padStart(4, '0')}`
      continue
    }
    console.error('dbAddOrder:', error?.message)
    return null
  }
  return null
}

export async function dbUpdateOrder(o) {
  const statusMap = { 
    VALIDATED: 'validated', 
    EN_ATTENTE: 'draft', 
    DRAFT: 'draft', 
    SENT: 'sent', 
    DELIVERED: 'delivered', 
    CANCELLED: 'cancelled' 
  }
  const dbStatus = statusMap[(o.status || 'DRAFT').toUpperCase()] || 'draft'

  const observationsPayload = JSON.stringify({
    items: o.items || [],
    paymentMethod: o.paymentMethod || 'Chèque',
    modeExpedition: o.modeExpedition || 'Transport Bardahl',
    remarque: o.remarque || '',
    promoNote: o.promoNote || '',
    remisePercent: o.remisePercent || 0,
    remiseMontant: o.remiseMontant || 0,
    voucherDiscount: o.voucherDiscount || 0,
    avoirDeduction: parseFloat(o.avoirDeduction) || 0,
    avoirOrderNumber: o.avoirOrderNumber || '',
    totalFreeItems: parseInt(o.totalFreeItems, 10) || 0,
    selectedPromoId: o.selectedPromoId || 'AUTO',
    appliedPromotions: o.appliedPromotions || [],
    hasAnormalPrice: !!o.hasAnormalPrice,
    commercialName: o.commercialName || '',
    commercialEmail: o.commercialEmail || '',
    clientName: o.clientName || '',
    clientIce: o.clientIce || '',
    clientCity: o.clientCity || '',
    clientPhone: o.clientPhone || '',
  })

  const targetId = o.id || o.dbId
  const { data, error } = await supabase.from('orders').update({
    order_number: o.orderNumber,
    order_date: o.date || new Date().toISOString(),
    status: dbStatus,
    total_ht: parseFloat(o.totalHt) || 0,
    total_discount: parseFloat(o.totalDiscount) || 0,
    total_tva: parseFloat(o.totalTva) || 0,
    total_ttc: parseFloat(o.totalTtc) || 0,
    observations: observationsPayload,
  }).eq('id', targetId).select().single()
  if (error) { console.error('dbUpdateOrder:', error.message); return null }
  return data
}

export async function dbUpdateOrderStatus(id, newStatus) {
  try {
    const statusMap = { 
      VALIDATED: 'validated', 
      EN_ATTENTE: 'draft', 
      DRAFT: 'draft', 
      SENT: 'sent', 
      DELIVERED: 'delivered', 
      CANCELLED: 'cancelled' 
    }
    const dbStatus = statusMap[(newStatus || '').toUpperCase()] || 'draft'
    const { data, error } = await supabase
      .from('orders')
      .update({ status: dbStatus })
      .eq('id', id)
      .select()
      .single()
    if (error) {
      console.error('dbUpdateOrderStatus error:', error.message)
      return null
    }
    return data
  } catch (e) {
    console.error('dbUpdateOrderStatus exception:', e)
    return null
  }
}

export async function dbDeleteOrder(id) {
  const { error } = await supabase.from('orders').delete().eq('id', id)
  if (error) { console.error('dbDeleteOrder:', error.message); return false }
  return true
}

// ─── PROMOTIONS ──────────────────────────────────────────────────────────────

export async function dbGetPromotions() {
  try {
    const { data, error } = await supabase
      .from('promotions')
      .select('*')
      .order('created_at', { ascending: false })
    if (error) {
      console.warn('dbGetPromotions notice:', error.message)
      return null
    }
    return (data || []).map(row => {
      let targetProductRefs = []
      if (row.target_product_ref) {
        targetProductRefs = String(row.target_product_ref).split(',').map(s => s.trim()).filter(Boolean)
      }

      const freeProductRefs = []
      const freeProductQuantities = {}
      if (row.free_product_ref) {
        const parts = String(row.free_product_ref).split(',').map(s => s.trim()).filter(Boolean)
        parts.forEach(part => {
          if (part.includes(':')) {
            const [r, qStr] = part.split(':')
            const rTrim = r.trim()
            const qVal = parseInt(qStr, 10) || 1
            if (rTrim) {
              freeProductRefs.push(rTrim)
              freeProductQuantities[rTrim] = qVal
            }
          } else {
            freeProductRefs.push(part)
            freeProductQuantities[part] = 1
          }
        })
      }

      return {
        id: row.id,
        name: row.name,
        description: row.description || '',
        type: row.type,
        targetType: row.target_type || 'FAMILY',
        targetFamily: row.target_family,
        targetProductId: row.target_product_id,
        targetProductRef: targetProductRefs[0] || row.target_product_ref || '',
        targetProductRefs: targetProductRefs.length > 0 ? targetProductRefs : (row.target_product_ref ? [row.target_product_ref] : []),
        targetProductName: row.target_product_name,
        threshold: (row.threshold !== null && row.threshold !== undefined && !isNaN(row.threshold)) ? parseFloat(row.threshold) : 1,
        discountPercent: parseFloat(row.discount_percent) || 0,
        freeItemType: row.free_item_type || 'SAME_PRODUCT',
        freeProductId: row.free_product_id,
        freeProductRef: freeProductRefs[0] || row.free_product_ref,
        freeProductRefs: freeProductRefs.slice(0, 3),
        freeProductQuantities: freeProductQuantities,
        freeProductName: row.free_product_name,
        freeQuantity: parseInt(row.free_quantity, 10) || 0,
        tiers: row.tiers || [],
        unitPrice: (row.unit_price !== undefined && row.unit_price !== null)
          ? parseFloat(row.unit_price)
          : ((row.tiers && row.tiers.length > 0 && row.tiers[0]?.unitPrice !== undefined) ? parseFloat(row.tiers[0].unitPrice) : undefined),
        voucherAmount: parseFloat(row.voucher_amount) || 0,
        isActive: row.is_active !== false,
        startDate: row.start_date || '2026-01-01',
        endDate: row.end_date || null
      }
    })
  } catch (e) {
    console.error('dbGetPromotions exception:', e)
    return null
  }
}

export async function dbAddPromotion(p) {
  try {
    const refsString = (p.targetProductRefs && Array.isArray(p.targetProductRefs) && p.targetProductRefs.length > 0)
      ? p.targetProductRefs.join(',')
      : (p.targetProductRef || null)

    const freeRefsList = (p.freeProductRefs && Array.isArray(p.freeProductRefs) && p.freeProductRefs.length > 0)
      ? p.freeProductRefs.slice(0, 3)
      : (p.freeProductRef ? [p.freeProductRef] : [])

    const freeQuantities = p.freeProductQuantities || {}
    const freeRefsString = freeRefsList.length > 0
      ? freeRefsList.map(r => `${r}:${freeQuantities[r] || 1}`).join(',')
      : (p.freeProductRef || null)

    const effectiveTiers = (p.tiers && p.tiers.length > 0)
      ? p.tiers
      : (p.type === 'TYPE_5' && parseFloat(p.unitPrice) > 0
          ? [{ id: 'tier_single', min: parseFloat(p.threshold) || 1, threshold: parseFloat(p.threshold) || 1, max: null, unitPrice: parseFloat(p.unitPrice) }]
          : [])

    const payload = {
      id: p.id || `promo_${Date.now()}`,
      name: p.name,
      description: p.description || '',
      type: p.type,
      target_type: p.targetType || 'FAMILY',
      target_family: p.targetFamily || null,
      target_product_id: p.targetProductId || null,
      target_product_ref: refsString,
      target_product_name: p.targetProductName || null,
      threshold: parseFloat(p.threshold) || 10,
      discount_percent: parseFloat(p.discountPercent) || 0,
      free_item_type: p.freeItemType || null,
      free_product_id: p.freeProductId || null,
      free_product_ref: freeRefsString,
      free_product_name: p.freeProductName || null,
      free_quantity: parseInt(p.freeQuantity, 10) || 0,
      tiers: effectiveTiers,
      voucher_amount: parseFloat(p.voucherAmount) || 0,
      is_active: p.isActive !== false,
      start_date: p.startDate || null,
      end_date: p.endDate || null
    }
    const { data, error } = await supabase.from('promotions').insert([payload]).select().single()
    if (error) { console.error('dbAddPromotion error:', error.message); return null }
    return data
  } catch (e) {
    console.error('dbAddPromotion exception:', e)
    return null
  }
}

export async function dbUpdatePromotion(p) {
  try {
    const refsString = (p.targetProductRefs && Array.isArray(p.targetProductRefs) && p.targetProductRefs.length > 0)
      ? p.targetProductRefs.join(',')
      : (p.targetProductRef || null)

    const freeRefsList = (p.freeProductRefs && Array.isArray(p.freeProductRefs) && p.freeProductRefs.length > 0)
      ? p.freeProductRefs.slice(0, 3)
      : (p.freeProductRef ? [p.freeProductRef] : [])

    const freeQuantities = p.freeProductQuantities || {}
    const freeRefsString = freeRefsList.length > 0
      ? freeRefsList.map(r => `${r}:${freeQuantities[r] || 1}`).join(',')
      : (p.freeProductRef || null)

    const effectiveTiers = (p.tiers && p.tiers.length > 0)
      ? p.tiers
      : (p.type === 'TYPE_5' && parseFloat(p.unitPrice) > 0
          ? [{ id: 'tier_single', min: parseFloat(p.threshold) || 1, threshold: parseFloat(p.threshold) || 1, max: null, unitPrice: parseFloat(p.unitPrice) }]
          : [])

    const payload = {
      name: p.name,
      description: p.description || '',
      type: p.type,
      target_type: p.targetType || 'FAMILY',
      target_family: p.targetFamily || null,
      target_product_id: p.targetProductId || null,
      target_product_ref: refsString,
      target_product_name: p.targetProductName || null,
      threshold: parseFloat(p.threshold) || 10,
      discount_percent: parseFloat(p.discountPercent) || 0,
      free_item_type: p.freeItemType || null,
      free_product_id: p.freeProductId || null,
      free_product_ref: freeRefsString,
      free_product_name: p.freeProductName || null,
      free_quantity: parseInt(p.freeQuantity, 10) || 0,
      tiers: effectiveTiers,
      voucher_amount: parseFloat(p.voucherAmount) || 0,
      is_active: p.isActive !== false,
      start_date: p.startDate || null,
      end_date: p.endDate || null
    }
    const { data, error } = await supabase.from('promotions').update(payload).eq('id', p.id).select().single()
    if (error) { console.error('dbUpdatePromotion error:', error.message); return null }
    return data
  } catch (e) {
    console.error('dbUpdatePromotion exception:', e)
    return null
  }
}

export async function dbDeletePromotion(id) {
  try {
    const { error } = await supabase.from('promotions').delete().eq('id', id)
    if (error) { console.error('dbDeletePromotion error:', error.message); return false }
    return true
  } catch (e) {
    console.error('dbDeletePromotion exception:', e)
    return false
  }
}

// ─── PRODUCTS ────────────────────────────────────────────────────────────────

export function rowToProduct(row) {
  let specs = {}
  if (row.technical_specs) {
    try {
      specs = typeof row.technical_specs === 'string' ? JSON.parse(row.technical_specs) : row.technical_specs
    } catch {}
  }
  const unitsPerBox = parseInt(specs.unitsPerBox || row.units_per_box || 1, 10) || 1
  const category = specs.category || specs.family || (row.category ? (row.category.code || row.category.name) : null) || row.category_id || 'ADDITIFS'

  return {
    id: row.id,
    dbId: row.id,
    code: row.code || row.reference || '',
    reference: row.reference || '',
    name: row.name || 'Produit Bardahl',
    description: row.description || '',
    viscosity: row.viscosity || '',
    volume: row.volume || '',
    packaging: row.packaging || `Carton de ${unitsPerBox}`,
    unitsPerBox: unitsPerBox,
    priceTtc: parseFloat(row.unit_price_ttc || 0),
    stock: (row.stock_quantity !== null && row.stock_quantity !== undefined && !Number.isNaN(parseInt(row.stock_quantity, 10))) ? Math.max(0, parseInt(row.stock_quantity, 10)) : 0,
    category: category,
    isActive: row.is_active !== false,
  }
}

export async function dbGetProducts() {
  try {
    const { data, error } = await supabase
      .from('products')
      .select('*, category:categories(*)')
      .order('name', { ascending: true })

    if (error) {
      console.warn('dbGetProducts notice:', error.message)
      return null
    }
    return (data || []).map(rowToProduct)
  } catch (e) {
    console.error('dbGetProducts exception:', e)
    return null
  }
}

export async function dbAddProduct(p) {
  try {
    const unitsPerBox = parseInt(p.unitsPerBox || 1, 10) || 1
    const category = p.category || 'ADDITIFS'
    const specs = {
      unitsPerBox,
      category,
      family: category
    }

    const payload = {
      code: p.code || p.reference || `REF-${Date.now()}`,
      reference: p.reference || '',
      name: p.name || 'Nouveau Produit Bardahl',
      description: p.description || '',
      packaging: p.packaging || `Carton de ${unitsPerBox}`,
      unit_price_ttc: parseFloat(p.priceTtc) || 0,
      tva_rate: 20,
      stock_quantity: (p.stock !== null && p.stock !== undefined && p.stock !== '' && !Number.isNaN(parseInt(p.stock, 10))) ? Math.max(0, parseInt(p.stock, 10)) : 0,
      unit: p.unit || 'Bidon',
      is_active: p.isActive !== false,
      technical_specs: JSON.stringify(specs)
    }

    const { data, error } = await supabase.from('products').insert([payload]).select().single()
    if (error) {
      console.error('dbAddProduct error:', error.message)
      return null
    }
    return rowToProduct(data)
  } catch (e) {
    console.error('dbAddProduct exception:', e)
    return null
  }
}

export async function dbUpdateProduct(p) {
  try {
    const unitsPerBox = parseInt(p.unitsPerBox || 1, 10) || 1
    const category = p.category || 'ADDITIFS'
    const specs = {
      unitsPerBox,
      category,
      family: category
    }

    const payload = {
      code: p.code || p.reference,
      reference: p.reference,
      name: p.name,
      description: p.description || '',
      packaging: p.packaging || `Carton de ${unitsPerBox}`,
      unit_price_ttc: parseFloat(p.priceTtc) || 0,
      tva_rate: 20,
      stock_quantity: (p.stock !== null && p.stock !== undefined && p.stock !== '' && !Number.isNaN(parseInt(p.stock, 10))) ? Math.max(0, parseInt(p.stock, 10)) : 0,
      is_active: p.isActive !== false,
      technical_specs: JSON.stringify(specs)
    }

    let target = p.dbId || p.id
    let res = null
    if (target && String(target).includes('-')) {
      const { data, error } = await supabase.from('products').update(payload).eq('id', target).select().single()
      if (!error && data) res = data
    }

    if (!res && p.reference) {
      const { data, error } = await supabase.from('products').update(payload).eq('reference', p.reference).select().single()
      if (!error && data) res = data
    }

    if (!res) {
      const { data: inserted, error: insertErr } = await supabase.from('products').insert([payload]).select().single()
      if (!insertErr && inserted) res = inserted
    }

    return res ? rowToProduct(res) : p
  } catch (e) {
    console.error('dbUpdateProduct exception:', e)
    return p
  }
}

export async function dbDeleteProduct(id, reference) {
  try {
    if (id && String(id).includes('-')) {
      await supabase.from('products').delete().eq('id', id)
    } else if (reference) {
      await supabase.from('products').delete().eq('reference', reference)
    }
    return true
  } catch (e) {
    console.error('dbDeleteProduct exception:', e)
    return false
  }
}

// ─── PRODUCT FAMILIES ────────────────────────────────────────────────────────

export function rowToProductFamily(row) {
  return {
    id: row.id,
    code: row.code,
    label: row.label || row.name,
    icon: row.icon || row.icon_name || '🏷️',
    color: row.color || '#FFD000',
    description: row.description || '',
    isActive: row.is_active !== false,
    sortOrder: row.sort_order || 0
  }
}

export async function dbGetProductFamilies() {
  try {
    // 1. Try dedicated product_families table
    const { data: famData, error: famErr } = await supabase
      .from('product_families')
      .select('*')
      .order('sort_order', { ascending: true })

    if (!famErr && famData && famData.length > 0) {
      return famData.map(rowToProductFamily)
    }

    // 2. Fallback to categories table if product_families not yet created
    const { data: catData, error: catErr } = await supabase
      .from('categories')
      .select('*')
      .order('created_at', { ascending: true })

    if (!catErr && catData && catData.length > 0) {
      return catData.map(c => ({
        id: c.id,
        code: c.code,
        label: c.name,
        icon: c.icon_name || '🏷️',
        color: '#FFD000',
        description: c.description || '',
        isActive: true,
        sortOrder: 0
      }))
    }

    return null
  } catch (e) {
    console.warn('dbGetProductFamilies exception:', e)
    return null
  }
}

export async function dbAddProductFamily(fam) {
  try {
    const code = (fam.code || fam.label || '').toUpperCase().replace(/[^A-Z0-9_]/g, '_')
    const payload = {
      id: fam.id || `fam_${Date.now()}`,
      code,
      label: fam.label,
      icon: fam.icon || '🏷️',
      color: fam.color || '#FFD000',
      description: fam.description || '',
      is_active: fam.isActive !== false,
      sort_order: fam.sortOrder || 10
    }

    let result = null

    // 1. Insert into product_families if table exists
    try {
      const { data, error } = await supabase
        .from('product_families')
        .upsert(payload, { onConflict: 'code' })
        .select()
        .single()
      if (!error && data) {
        result = rowToProductFamily(data)
      }
    } catch (e) {
      // product_families table might not exist yet
    }

    // 2. Also sync to categories table for referential integrity
    try {
      await supabase.from('categories').upsert({
        name: fam.label,
        code,
        description: fam.description || '',
        icon_name: fam.icon || '🏷️'
      }, { onConflict: 'code' })
    } catch (e) {
      console.warn('Sync to categories notice:', e)
    }

    return result || { ...fam, code, id: payload.id }
  } catch (e) {
    console.error('dbAddProductFamily exception:', e)
    return fam
  }
}

export async function dbUpdateProductFamily(fam) {
  try {
    const code = (fam.code || fam.label || '').toUpperCase().replace(/[^A-Z0-9_]/g, '_')
    const payload = {
      code,
      label: fam.label,
      icon: fam.icon || '🏷️',
      color: fam.color || '#FFD000',
      description: fam.description || '',
      is_active: fam.isActive !== false,
      sort_order: fam.sortOrder || 10
    }

    // 1. Update product_families table
    try {
      if (fam.id) {
        await supabase.from('product_families').update(payload).eq('id', fam.id)
      } else {
        await supabase.from('product_families').update(payload).eq('code', code)
      }
    } catch (e) {}

    // 2. Sync to categories table
    try {
      await supabase.from('categories').update({
        name: fam.label,
        description: fam.description || '',
        icon_name: fam.icon || '🏷️'
      }).eq('code', code)
    } catch (e) {}

    return fam
  } catch (e) {
    console.error('dbUpdateProductFamily exception:', e)
    return fam
  }
}

export async function dbDeleteProductFamily(id, code) {
  try {
    // 1. Delete from product_families
    try {
      if (id) {
        await supabase.from('product_families').delete().eq('id', id)
      } else if (code) {
        await supabase.from('product_families').delete().eq('code', code)
      }
    } catch (e) {}

    // 2. Delete from categories if present
    try {
      if (code) {
        await supabase.from('categories').delete().eq('code', code)
      }
    } catch (e) {}

    return true
  } catch (e) {
    console.error('dbDeleteProductFamily exception:', e)
    return false
  }
}

// ─── DEVIS / ESTIMATIONS ─────────────────────────────────────────────────────

export function rowToDevis(row) {
  let details = {}
  if (row.details) {
    try {
      details = typeof row.details === 'string' ? JSON.parse(row.details) : row.details
    } catch {}
  }
  return {
    id: row.id,
    dbId: row.id,
    devisNumber: row.devis_number || row.devisNumber,
    date: row.date ? String(row.date).substring(0, 10) : new Date().toISOString().substring(0, 10),
    validityDate: row.validity_date || details.validityDate || '',
    status: (row.status || 'EN_ATTENTE').toUpperCase(),
    totalHt: parseFloat(row.total_ht || 0),
    totalDiscount: parseFloat(row.total_discount || 0),
    totalTva: parseFloat(row.total_tva || 0),
    totalTtc: parseFloat(row.total_ttc || 0),
    convertedOrderNumber: row.converted_order_number || details.convertedOrderNumber || '',
    convertedOrderId: row.converted_order_id || details.convertedOrderId || null,
    convertedAt: row.converted_at || details.convertedAt || null,
    commercialDbId: row.commercial_id || details.commercialDbId,
    commercialName: details.commercialName || '',
    commercialEmail: details.commercialEmail || '',
    clientDbId: row.client_id || details.clientDbId,
    clientName: details.clientName || '',
    clientIce: details.clientIce || '',
    clientCity: details.clientCity || '',
    clientAddress: details.clientAddress || '',
    clientPhone: details.clientPhone || '',
    paymentMethod: details.paymentMethod || 'Chèque',
    modeExpedition: details.modeExpedition || 'Transport Bardahl',
    remisePercent: parseFloat(details.remisePercent || 0),
    remiseMontant: parseFloat(details.remiseMontant || 0),
    voucherDiscount: parseFloat(details.voucherDiscount || 0),
    totalFreeItems: parseInt(details.totalFreeItems || 0, 10),
    promoNote: details.promoNote || '',
    selectedPromoId: details.selectedPromoId || 'AUTO',
    appliedPromotions: details.appliedPromotions || [],
    remarque: details.remarque || '',
    items: details.items || [],
    createdAt: row.created_at || details.createdAt || new Date().toISOString()
  }
}

// ─── DEVIS / ESTIMATIONS (Stored via Supabase logs table with entity = 'devis') ────────

export async function dbGetDevis() {
  try {
    const { data, error } = await supabase
      .from('logs')
      .select('*')
      .eq('entity', 'devis')
      .order('created_at', { ascending: false })

    if (error) {
      console.warn('Error fetching devis from logs:', error)
      return null
    }

    // 15-NEW-01: Dédupliquer uniquement les lignes fantômes partageant exactement le même details.id
    // (tout en conservant des devis distincts même s'ils portaient historiquement un même numéro)
    const byEntityId = new Map()
    for (const r of (data || [])) {
      const details = r.details || {}
      const logicalId = details.id || r.id
      if (byEntityId.has(logicalId)) {
        byEntityId.get(logicalId)._allDbIds.push(r.id)
        continue
      }
      byEntityId.set(logicalId, {
        id: logicalId,
        dbId: r.id,
        _allDbIds: [r.id],
        devisNumber: details.devisNumber || r.action?.replace('DEVIS_', '') || 'DEV',
        date: details.date || (r.created_at ? String(r.created_at).substring(0, 10) : new Date().toISOString().substring(0, 10)),
        validityDate: details.validityDate || '',
        status: (details.status || 'EN_ATTENTE').toUpperCase(),
        totalHt: parseFloat(details.totalHt || 0),
        totalDiscount: parseFloat(details.totalDiscount || 0),
        totalTva: parseFloat(details.totalTva || 0),
        totalTtc: parseFloat(details.totalTtc || 0),
        convertedOrderNumber: details.convertedOrderNumber || '',
        convertedOrderId: details.convertedOrderId || null,
        convertedAt: details.convertedAt || null,
        commercialDbId: details.commercialDbId || r.entity_id || '',
        commercialName: details.commercialName || '',
        commercialEmail: details.commercialEmail || '',
        clientDbId: details.clientDbId || '',
        clientName: details.clientName || '',
        clientIce: details.clientIce || '',
        clientCity: details.clientCity || '',
        clientAddress: details.clientAddress || '',
        clientPhone: details.clientPhone || '',
        paymentMethod: details.paymentMethod || 'Chèque',
        modeExpedition: details.modeExpedition || 'Transport Bardahl',
        remisePercent: parseFloat(details.remisePercent || 0),
        remiseMontant: parseFloat(details.remiseMontant || 0),
        voucherDiscount: parseFloat(details.voucherDiscount || 0),
        totalFreeItems: parseInt(details.totalFreeItems || 0, 10),
        promoNote: details.promoNote || '',
        selectedPromoId: details.selectedPromoId || 'AUTO',
        appliedPromotions: details.appliedPromotions || [],
        remarque: details.remarque || '',
        items: details.items || [],
        createdAt: details.createdAt || r.created_at
      })
    }
    return Array.from(byEntityId.values())
  } catch (e) {
    console.warn('Exception in dbGetDevis:', e)
    return null
  }
}

export async function dbGetNextDevisNumber() {
  const now = new Date()
  const mm = String(now.getMonth() + 1).padStart(2, '0')
  const yy = String(now.getFullYear()).slice(-2)
  const prefix = `DEV-${mm}/${yy}-`
  let maxSeq = 0
  try {
    const { data: rows } = await supabase
      .from('logs')
      .select('details')
      .eq('entity', 'devis')
    ;(rows || []).forEach(r => {
      const num = String(r.details?.devisNumber || '')
      if (num.startsWith(prefix)) {
        const seq = parseInt(num.slice(prefix.length), 10)
        if (!isNaN(seq) && seq > maxSeq) maxSeq = seq
      }
    })
  } catch (e) {
    console.warn('dbGetNextDevisNumber notice:', e)
  }
  return {
    nextNumber: `${prefix}${String(maxSeq + 1).padStart(4, '0')}`,
    existingNumbers: []
  }
}

export async function dbAddDevis(d) {
  try {
    const devId = d.id || (typeof crypto !== 'undefined' && crypto.randomUUID ? crypto.randomUUID() : `dev_${Date.now()}_${Math.random().toString(36).substring(2, 9)}`)

    // 15-NEW-01: Vérifier la numérotation globale de tous les devis en base (tous commerciaux confondus)
    let finalDevisNumber = d.devisNumber
    try {
      const { data: rows } = await supabase
        .from('logs')
        .select('details')
        .eq('entity', 'devis')
      const allNums = new Set((rows || []).map(r => r.details?.devisNumber).filter(Boolean))
      if (!finalDevisNumber || allNums.has(finalDevisNumber)) {
        const now = new Date()
        const mm = String(now.getMonth() + 1).padStart(2, '0')
        const yy = String(now.getFullYear()).slice(-2)
        const prefix = `DEV-${mm}/${yy}-`
        let maxSeq = 0
        allNums.forEach(num => {
          if (String(num).startsWith(prefix)) {
            const seq = parseInt(String(num).slice(prefix.length), 10)
            if (!isNaN(seq) && seq > maxSeq) maxSeq = seq
          }
        })
        finalDevisNumber = `${prefix}${String(maxSeq + 1).padStart(4, '0')}`
      }
    } catch (numErr) {
      console.warn('Devis global numbering notice:', numErr)
    }

    const fullDevis = {
      id: devId,
      devisNumber: finalDevisNumber,
      commercialDbId: d.commercialDbId,
      commercialName: d.commercialName,
      commercialEmail: d.commercialEmail,
      clientDbId: d.clientDbId,
      clientName: d.clientName,
      clientIce: d.clientIce,
      clientCity: d.clientCity,
      clientAddress: d.clientAddress,
      clientPhone: d.clientPhone,
      date: d.date || new Date().toISOString().substring(0, 10),
      validityDate: d.validityDate || '',
      status: (d.status || 'EN_ATTENTE').toUpperCase(),
      totalHt: parseFloat(d.totalHt || 0),
      totalDiscount: parseFloat(d.totalDiscount || 0),
      totalTva: parseFloat(d.totalTva || 0),
      totalTtc: parseFloat(d.totalTtc || 0),
      paymentMethod: d.paymentMethod || 'Chèque',
      modeExpedition: d.modeExpedition || 'Transport Bardahl',
      remisePercent: parseFloat(d.remisePercent || 0),
      remiseMontant: parseFloat(d.remiseMontant || 0),
      voucherDiscount: parseFloat(d.voucherDiscount || 0),
      totalFreeItems: parseInt(d.totalFreeItems || 0, 10),
      promoNote: d.promoNote || '',
      selectedPromoId: d.selectedPromoId || 'AUTO',
      appliedPromotions: d.appliedPromotions || [],
      remarque: d.remarque || '',
      items: d.items || [],
      convertedOrderNumber: d.convertedOrderNumber || null,
      convertedOrderId: d.convertedOrderId || null,
      convertedAt: d.convertedAt || null,
      createdAt: d.createdAt || new Date().toISOString()
    }

    const { data, error } = await supabase
      .from('logs')
      .insert([{
        action: 'DEVIS_' + fullDevis.status,
        entity: 'devis',
        entity_id: d.commercialDbId && String(d.commercialDbId).includes('-') ? d.commercialDbId : null,
        details: fullDevis
      }])
      .select()
      .single()

    if (error) {
      console.warn('Error adding devis to Supabase logs:', error)
      return null
    }

    return {
      ...fullDevis,
      dbId: data.id,
      _allDbIds: [data.id]
    }
  } catch (e) {
    console.warn('Exception in dbAddDevis:', e)
    return null
  }
}

export async function dbUpdateDevis(d) {
  try {
    const fullDevis = {
      id: d.id,
      devisNumber: d.devisNumber,
      commercialDbId: d.commercialDbId,
      commercialName: d.commercialName,
      commercialEmail: d.commercialEmail,
      clientDbId: d.clientDbId,
      clientName: d.clientName,
      clientIce: d.clientIce,
      clientCity: d.clientCity,
      clientAddress: d.clientAddress,
      clientPhone: d.clientPhone,
      date: d.date || new Date().toISOString().substring(0, 10),
      validityDate: d.validityDate || '',
      status: (d.status || 'EN_ATTENTE').toUpperCase(),
      totalHt: parseFloat(d.totalHt || 0),
      totalDiscount: parseFloat(d.totalDiscount || 0),
      totalTva: parseFloat(d.totalTva || 0),
      totalTtc: parseFloat(d.totalTtc || 0),
      paymentMethod: d.paymentMethod || 'Chèque',
      modeExpedition: d.modeExpedition || 'Transport Bardahl',
      remisePercent: parseFloat(d.remisePercent || 0),
      remiseMontant: parseFloat(d.remiseMontant || 0),
      voucherDiscount: parseFloat(d.voucherDiscount || 0),
      totalFreeItems: parseInt(d.totalFreeItems || 0, 10),
      promoNote: d.promoNote || '',
      selectedPromoId: d.selectedPromoId || 'AUTO',
      appliedPromotions: d.appliedPromotions || [],
      remarque: d.remarque || '',
      items: d.items || [],
      convertedOrderNumber: d.convertedOrderNumber || null,
      convertedOrderId: d.convertedOrderId || null,
      convertedAt: d.convertedAt || null,
      updatedAt: new Date().toISOString()
    }

    const { data: rows } = await supabase
      .from('logs')
      .select('id, details')
      .eq('entity', 'devis')
      .order('created_at', { ascending: false })

    const matchingRows = (rows || []).filter(r =>
      (d.dbId && r.id === d.dbId) ||
      (d.id && (r.details?.id === d.id || r.id === d.id))
    )

    if (matchingRows.length > 0) {
      const primaryRow = (d.dbId && matchingRows.find(r => r.id === d.dbId)) || matchingRows[0]
      await supabase
        .from('logs')
        .update({
          action: 'DEVIS_' + fullDevis.status,
          details: fullDevis
        })
        .eq('id', primaryRow.id)

      // Nettoyer d'éventuels doublons fantômes ayant exactement le même details.id
      for (const extra of matchingRows) {
        if (extra.id !== primaryRow.id && d.id && extra.details?.id === d.id) {
          await supabase.from('logs').delete().eq('id', extra.id)
        }
      }
    } else {
      await dbAddDevis(fullDevis)
    }

    return fullDevis
  } catch (e) {
    console.warn('Exception in dbUpdateDevis:', e)
    return null
  }
}

export async function dbDeleteDevis(id, dbId = null, allDbIds = null) {
  try {
    // 15-NEW-01: Supprimer le devis ciblé (et tout doublon fantôme partageant exactement le même details.id)
    let deletedAny = false

    if (Array.isArray(allDbIds) && allDbIds.length > 0) {
      for (const rId of allDbIds) {
        if (rId && String(rId).includes('-')) {
          const { data: delRows, error } = await supabase.from('logs').delete().eq('id', rId).select('id')
          if (!error && delRows && delRows.length > 0) deletedAny = true
        }
      }
    } else if (dbId && String(dbId).includes('-')) {
      const { data: deletedByDbId, error } = await supabase
        .from('logs')
        .delete()
        .eq('id', dbId)
        .select('id')
      if (!error && deletedByDbId && deletedByDbId.length > 0) deletedAny = true
    }

    // S'assurer qu'aucun doublon fantôme partageant exactement le même details.id ne subsiste après rafraîchissement
    if (id) {
      const { data: rows } = await supabase
        .from('logs')
        .select('id, details')
        .eq('entity', 'devis')

      const matchingRows = (rows || []).filter(r => r.details?.id === id || r.id === id || (dbId && r.id === dbId))
      for (const r of matchingRows) {
        const { data: delRows, error } = await supabase.from('logs').delete().eq('id', r.id).select('id')
        if (!error && delRows && delRows.length > 0) deletedAny = true
      }
    }

    return deletedAny
  } catch (e) {
    return false
  }
}

// ─── REALTIME ────────────────────────────────────────────────────────────────

export function subscribeToTable(table, callback) {
  try {
    const rand = Math.random().toString(36).substring(2, 9)
    const channelId = `realtime-${table}-${Date.now()}-${rand}`

    // Remove any previous channel with identical name if any
    try {
      const existing = supabase.getChannels().find(c => c.topic === `realtime:${channelId}`)
      if (existing) {
        supabase.removeChannel(existing)
      }
    } catch (_) {}

    const channel = supabase.channel(channelId)

    // Strictly protect against 'cannot add postgres_changes callbacks after subscribe()'
    try {
      if (channel && typeof channel.on === 'function') {
        channel.on('postgres_changes', { event: '*', schema: 'public', table }, (payload) => {
          try {
            if (typeof callback === 'function') {
              callback(payload)
            }
          } catch (err) {
            console.warn('Realtime callback execution error:', err)
          }
        })

        channel.subscribe((status, err) => {
          if (err) {
            console.warn(`Realtime subscription error on ${table}:`, err)
          }
        })
      }
    } catch (onErr) {
      console.warn('Could not register postgres_changes listener:', onErr)
      try { supabase.removeChannel(channel) } catch (_) {}
      return null
    }

    return channel
  } catch (e) {
    console.warn('Realtime subscribe error:', e)
    return null
  }
}

export function unsubscribeChannel(channel) {
  try {
    if (channel) supabase.removeChannel(channel)
  } catch (e) {
    console.warn('Realtime unsubscribe error:', e)
  }
}

// ─── MAC FILTERING & DEVICE SECURITY ─────────────────────────────────────────

export function rowToCommercialDevice(row) {
  return {
    id: row.id,
    commercialId: row.commercial_id,
    macAddress: (row.mac_address || '').toUpperCase().trim(),
    deviceName: row.device_name || 'Appareil Android',
    deviceModel: row.device_model || 'Android Device',
    isActive: row.is_active !== false,
    addedAt: row.added_at || row.created_at || new Date().toISOString(),
    lastUsedAt: row.last_used_at || null
  }
}

// ─── MAC FILTERING & DEVICE SECURITY (Stored via Supabase logs table) ────────

export async function dbGetCommercialDevices() {
  try {
    const { data, error } = await supabase
      .from('logs')
      .select('*')
      .eq('entity', 'commercial_device')
      .order('created_at', { ascending: false })

    if (error) {
      console.warn('Error fetching commercial devices from Supabase logs:', error)
      return null
    }

    return (data || []).map(r => ({
      dbRowId: r.id,
      id: r.details?.id || r.id,
      commercialId: r.details?.commercialId || r.entity_id,
      macAddress: (r.details?.macAddress || '').toUpperCase().trim(),
      deviceName: r.details?.deviceName || 'Appareil Android',
      deviceModel: r.details?.deviceModel || 'Android Device',
      isActive: r.details?.isActive !== false,
      addedAt: r.details?.addedAt || r.created_at,
      lastUsedAt: r.details?.lastUsedAt || null
    }))
  } catch (e) {
    console.warn('Exception fetching commercial devices:', e)
    return null
  }
}

export async function dbAddCommercialDevice(device) {
  try {
    const devId = device.id || 'dev_' + Date.now() + '_' + Math.random().toString(36).substring(2, 7)
    const cleanDevice = {
      id: devId,
      commercialId: device.commercialId,
      macAddress: (device.macAddress || '').toUpperCase().trim(),
      deviceName: device.deviceName || 'Appareil Android Commercial',
      deviceModel: device.deviceModel || 'Android Device',
      isActive: device.isActive !== false,
      addedAt: device.addedAt || new Date().toISOString(),
      lastUsedAt: device.lastUsedAt || null
    }

    const { data, error } = await supabase
      .from('logs')
      .insert([{
        action: 'DEVICE_REGISTERED',
        entity: 'commercial_device',
        entity_id: device.commercialId && device.commercialId.includes('-') ? device.commercialId : null,
        details: cleanDevice
      }])
      .select()
      .single()

    if (error) {
      console.warn('Error adding commercial device:', error)
      return null
    }

    return {
      dbRowId: data.id,
      ...cleanDevice
    }
  } catch (e) {
    console.warn('Exception adding commercial device:', e)
    return null
  }
}

export async function dbUpdateCommercialDevice(device) {
  try {
    const targetId = device.dbRowId || device.id
    const cleanDevice = {
      id: device.id,
      commercialId: device.commercialId,
      macAddress: (device.macAddress || '').toUpperCase().trim(),
      deviceName: device.deviceName,
      deviceModel: device.deviceModel,
      isActive: device.isActive !== false,
      addedAt: device.addedAt,
      lastUsedAt: device.lastUsedAt || new Date().toISOString()
    }

    if (device.dbRowId) {
      await supabase
        .from('logs')
        .update({ details: cleanDevice })
        .eq('id', device.dbRowId)
    } else {
      // Find row matching details->>id
      const { data: found } = await supabase
        .from('logs')
        .select('id, details')
        .eq('entity', 'commercial_device')

      const row = (found || []).find(r => r.details?.id === device.id || r.details?.macAddress === device.macAddress)
      if (row) {
        await supabase
          .from('logs')
          .update({ details: cleanDevice })
          .eq('id', row.id)
      }
    }

    return cleanDevice
  } catch (e) {
    console.warn('Exception updating commercial device:', e)
    return null
  }
}

export async function dbDeleteCommercialDevice(id) {
  try {
    // Delete by row id or by details id
    const { error } = await supabase
      .from('logs')
      .delete()
      .eq('id', id)

    if (!error) return true

    // Fallback: search by details->>id
    const { data: found } = await supabase
      .from('logs')
      .select('id, details')
      .eq('entity', 'commercial_device')

    const row = (found || []).find(r => r.details?.id === id || r.id === id)
    if (row) {
      await supabase.from('logs').delete().eq('id', row.id)
      return true
    }

    return false
  } catch (e) {
    return false
  }
}

export async function dbGetMacSecurityLogs() {
  try {
    const { data, error } = await supabase
      .from('logs')
      .select('*')
      .eq('entity', 'mac_security_log')
      .order('created_at', { ascending: false })
      .limit(100)

    if (error) {
      console.warn('Error fetching mac security logs:', error)
      return null
    }

    return (data || []).map(r => ({
      id: r.id,
      commercialId: r.details?.commercialId || r.entity_id || '',
      commercialName: r.details?.commercialName || 'Commercial Terrain',
      commercialEmail: r.details?.commercialEmail || '',
      attemptedMac: (r.details?.attemptedMac || '').toUpperCase().trim(),
      deviceModel: r.details?.deviceModel || 'Android Device',
      status: r.details?.status || (r.action?.includes('BLOCKED') ? 'BLOCKED' : 'AUTHORIZED'),
      reason: r.details?.reason || (r.action?.includes('BLOCKED') ? 'Tentative refusée' : 'Connexion autorisée'),
      ipAddress: r.details?.ipAddress || 'Réseau Mobile / Wi-Fi',
      createdAt: r.details?.timestamp || r.created_at
    }))
  } catch (e) {
    console.warn('Exception fetching mac security logs:', e)
    return null
  }
}

export async function dbAddMacSecurityLog(log) {
  try {
    const status = (log.status || 'BLOCKED').toUpperCase()
    const payload = {
      commercialId: log.commercialId || log.commercial_id || null,
      commercialName: log.commercialName || '',
      commercialEmail: log.commercialEmail || '',
      attemptedMac: (log.attemptedMac || '').toUpperCase().trim(),
      deviceModel: log.deviceModel || 'Android Device',
      status: status,
      reason: log.reason || (status === 'BLOCKED' ? 'Tentative depuis un appareil non enregistré' : 'Appareil autorisé conforme'),
      ipAddress: log.ipAddress || 'Réseau Mobile / Wi-Fi',
      timestamp: log.createdAt || new Date().toISOString()
    }

    const { data, error } = await supabase
      .from('logs')
      .insert([{
        action: 'MAC_ATTEMPT_' + status,
        entity: 'mac_security_log',
        entity_id: payload.commercialId && payload.commercialId.includes('-') ? payload.commercialId : null,
        details: payload
      }])
      .select()
      .single()

    if (error) {
      console.warn('Error adding mac security log:', error)
      return null
    }

    return {
      id: data.id,
      ...payload,
      createdAt: data.created_at
    }
  } catch (e) {
    console.warn('Exception adding mac security log:', e)
    return null
  }
}

export async function dbGetMacSecurityConfig() {
  try {
    const { data, error } = await supabase
      .from('logs')
      .select('*')
      .eq('entity', 'mac_filtering_config')
      .limit(1)

    if (error || !data || data.length === 0) return null
    return data[0].details
  } catch (e) {
    return null
  }
}

export async function dbSaveMacSecurityConfig(config) {
  try {
    const { data: existing } = await supabase
      .from('logs')
      .select('id')
      .eq('entity', 'mac_filtering_config')
      .limit(1)

    if (existing && existing.length > 0) {
      await supabase
        .from('logs')
        .update({ details: config, action: 'CONFIG_UPDATED' })
        .eq('id', existing[0].id)
    } else {
      await supabase
        .from('logs')
        .insert([{
          action: 'CONFIG_INIT',
          entity: 'mac_filtering_config',
          details: config
        }])
    }
    return true
  } catch (e) {
    return false
  }
}
