package com.larkpdf.app.data

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Donasi sukarela lewat Google Play Billing (wajib menurut kebijakan pembayaran Play).
 * Produk sekali beli yang bisa diulang (consumable): tidak membuka fitur apa pun.
 * "Jumlah lain" = produk Rp10.000 dengan multi-quantity (jumlahnya dipilih di keranjang Play).
 *
 * Sebelum produk aktif di Play Console, [pilihan] tetap berisi harga cadangan dan
 * [beli] mengembalikan false.
 */
class Donasi(context: Context) : PurchasesUpdatedListener {
    data class Nominal(val id: String, val harga: String, val detail: ProductDetails?, val offer: ProductDetails.OneTimePurchaseOfferDetails?)

    private val _pilihan = MutableStateFlow(PRODUK.zip(CADANGAN) { id, harga -> Nominal(id, harga, null, null) })
    val pilihan: StateFlow<List<Nominal>> = _pilihan.asStateFlow()

    private val _terimaKasih = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val terimaKasih: SharedFlow<Unit> = _terimaKasih.asSharedFlow()

    private val klien = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun sambung() {
        if (klien.isReady) return
        klien.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(hasil: BillingResult) {
                if (hasil.responseCode == BillingClient.BillingResponseCode.OK) {
                    ambilProduk()
                    habiskanSisa()
                }
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    /** False bila produk belum termuat dari Play (app belum di Play / offline). */
    fun beli(activity: Activity, id: String): Boolean {
        val n = _pilihan.value.firstOrNull { it.id == id } ?: return false
        val detail = n.detail ?: return false
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(detail)
                        .apply { n.offer?.offerToken?.let(::setOfferToken) }
                        .build(),
                ),
            )
            .build()
        return klien.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(hasil: BillingResult, pembelian: MutableList<Purchase>?) {
        if (hasil.responseCode == BillingClient.BillingResponseCode.OK) pembelian?.forEach(::habiskan)
    }

    private fun ambilProduk() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                PRODUK.map {
                    QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
                },
            )
            .build()
        klien.queryProductDetailsAsync(params) { hasil, kueri ->
            if (hasil.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            val peta = kueri.productDetailsList.associateBy { it.productId }
            _pilihan.value = _pilihan.value.map { n ->
                val detail = peta[n.id] ?: return@map n
                val offer = detail.oneTimePurchaseOfferDetailsList
                    ?.filter { it.rentalDetails == null && it.preorderDetails == null }
                    ?.minByOrNull { it.priceAmountMicros }
                val harga = offer?.formattedPrice ?: @Suppress("DEPRECATION") detail.oneTimePurchaseOfferDetails?.formattedPrice ?: n.harga
                Nominal(n.id, harga, detail, offer)
            }
        }
    }

    /** Pembelian yang belum di-consume (mis. app tertutup setelah membayar) dituntaskan. */
    private fun habiskanSisa() {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        klien.queryPurchasesAsync(params) { hasil, pembelian ->
            if (hasil.responseCode == BillingClient.BillingResponseCode.OK) pembelian.forEach(::habiskan)
        }
    }

    private fun habiskan(pembelian: Purchase) {
        if (pembelian.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val params = ConsumeParams.newBuilder().setPurchaseToken(pembelian.purchaseToken).build()
        klien.consumeAsync(params) { hasil, _ ->
            if (hasil.responseCode == BillingClient.BillingResponseCode.OK) _terimaKasih.tryEmit(Unit)
        }
    }

    companion object {
        /** ID produk di Play Console (consumable). Buat dengan ID yang sama persis. */
        val PRODUK = listOf("dukung_10000", "dukung_20000", "dukung_50000", "dukung_100000")
        const val JUMLAH_LAIN = "dukung_10000"
        private val CADANGAN = listOf("Rp10.000", "Rp20.000", "Rp50.000", "Rp100.000")
    }
}
