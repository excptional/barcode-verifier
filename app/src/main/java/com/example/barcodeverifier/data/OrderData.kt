package com.example.barcodeverifier.data

import android.content.Context
import org.json.JSONObject

data class PlacementInfo(
    val storeSection: String?,
    val floor: String?,
    val aisle: String?,
    val rack: String?,
    val shelf: String?,
    val bin: String?
) {
    val formatted: String
        get() = buildString {
            if (!floor.isNullOrBlank()) append("Floor: $floor")
            if (!aisle.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Aisle: $aisle")
            }
            if (!shelf.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Shelf: $shelf")
            }
            if (!bin.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Bin: $bin")
            }
            if (isEmpty() && !storeSection.isNullOrBlank()) {
                append(storeSection)
            }
        }.ifEmpty { "General Storage" }
}

data class ProductInfo(
    val name: String,
    val brand: String?,
    val category: String?,
    val placement: PlacementInfo
)

data class SampleBox(
    val barcode: String,
    val boxNumber: Int,
    val quantity: Int,
    val weightKg: Double,
    val product: ProductInfo
)

data class ShipperInfo(
    val name: String,
    val company: String
)

data class SampleOrder(
    val orderId: String,
    val shipmentId: String?,
    val carrier: String?,
    val shipper: ShipperInfo,
    val totalBoxes: Int,
    val boxes: List<SampleBox>
)

object OrderLoader {
    private var cachedOrders: List<SampleOrder>? = null

    fun loadOrders(context: Context): List<SampleOrder> {
        cachedOrders?.let { return it }
        return try {
            val jsonString = context.assets.open("orders_sample.json").bufferedReader().use { it.readText() }
            val jsonObj = JSONObject(jsonString)
            val jsonArray = jsonObj.getJSONArray("orders")
            val list = mutableListOf<SampleOrder>()
            for (i in 0 until jsonArray.length()) {
                val o = jsonArray.getJSONObject(i)
                val orderId = o.optString("order_id")
                val shipmentId = o.optString("shipment_id")
                val carrier = o.optString("carrier")
                val shipperObj = o.optJSONObject("shipper")
                val shipper = ShipperInfo(
                    name = shipperObj?.optString("name") ?: "Unknown Shipper",
                    company = shipperObj?.optString("company") ?: "Unknown Company"
                )
                val totalBoxes = o.optInt("total_boxes", 0)
                val boxesArray = o.optJSONArray("boxes") ?: org.json.JSONArray()
                val boxes = mutableListOf<SampleBox>()
                for (j in 0 until boxesArray.length()) {
                    val b = boxesArray.getJSONObject(j)
                    val barcode = b.optString("barcode")
                    val boxNumber = b.optInt("box_number", j + 1)
                    val quantity = b.optInt("quantity", 1)
                    val weightKg = b.optDouble("weight_kg", 0.0)
                    val p = b.optJSONObject("product")
                    val prodName = p?.optString("name") ?: "Product #$boxNumber"
                    val brand = p?.optString("brand")
                    val category = p?.optString("category")
                    val pl = p?.optJSONObject("placement")
                    val placement = PlacementInfo(
                        storeSection = pl?.optString("store_section"),
                        floor = pl?.optString("floor"),
                        aisle = pl?.optString("aisle"),
                        rack = pl?.optString("rack"),
                        shelf = pl?.optString("shelf"),
                        bin = pl?.optString("bin")
                    )
                    boxes.add(
                        SampleBox(
                            barcode = barcode,
                            boxNumber = boxNumber,
                            quantity = quantity,
                            weightKg = weightKg,
                            product = ProductInfo(name = prodName, brand = brand, category = category, placement = placement)
                        )
                    )
                }
                list.add(
                    SampleOrder(
                        orderId = orderId,
                        shipmentId = shipmentId,
                        carrier = carrier,
                        shipper = shipper,
                        totalBoxes = totalBoxes.coerceAtLeast(boxes.size),
                        boxes = boxes
                    )
                )
            }
            cachedOrders = list
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun findOrder(context: Context, orderId: String): SampleOrder? {
        val orders = loadOrders(context)
        return orders.firstOrNull { it.orderId.equals(orderId.trim(), ignoreCase = true) }
    }
}
