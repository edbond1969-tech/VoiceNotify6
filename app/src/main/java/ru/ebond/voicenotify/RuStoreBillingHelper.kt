package ru.ebond.voicenotify

import android.content.Context
import android.util.Log
import ru.rustore.sdk.pay.RuStorePayClient
import ru.rustore.sdk.pay.model.PreferredPurchaseType
import ru.rustore.sdk.pay.model.ProductId
import ru.rustore.sdk.pay.model.ProductPurchase
import ru.rustore.sdk.pay.model.ProductPurchaseParams
import ru.rustore.sdk.pay.model.ProductPurchaseStatus
import ru.rustore.sdk.pay.model.ProductType
import ru.rustore.sdk.pay.model.PurchaseAvailabilityResult

object RuStoreBillingHelper {

    const val PRO_PRODUCT_ID = "pro_forever"
    private const val TAG = "VoiceNotifyPay"

    fun syncPurchases(context: Context, onFinished: (isPro: Boolean) -> Unit) {
        val interactor = RuStorePayClient.instance.getPurchaseInteractor()

        interactor.getPurchases(productType = ProductType.NON_CONSUMABLE_PRODUCT)
            .addOnSuccessListener { purchases ->
                val hasActivePro = purchases.any { purchase ->
                    purchase is ProductPurchase &&
                            purchase.productId.value == PRO_PRODUCT_ID &&
                            (purchase.status == ProductPurchaseStatus.CONFIRMED ||
                                    purchase.status == ProductPurchaseStatus.PAID)
                }

                if (hasActivePro) {
                    TrialManager.setPro(context, true)
                }
                onFinished(TrialManager.isPro(context))
            }
            .addOnFailureListener { error ->
                Log.w(TAG, "Синхронизация покупок RuStore: ${error.message}")
                onFinished(TrialManager.isPro(context))
            }
    }

    fun startProPurchase(
        context: Context,
        onSuccess: () -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit
    ) {
        val interactor = RuStorePayClient.instance.getPurchaseInteractor()

        interactor.getPurchaseAvailability()
            .addOnSuccessListener { availability ->
                when (availability) {
                    is PurchaseAvailabilityResult.Available -> {
                        val params = ProductPurchaseParams(
                            productId = ProductId(PRO_PRODUCT_ID)
                        )

                        interactor.purchase(
                            params = params,
                            preferredPurchaseType = PreferredPurchaseType.ONE_STEP
                        )
                            .addOnSuccessListener {
                                TrialManager.setPro(context, true)
                                onSuccess()
                            }
                            .addOnFailureListener { throwable ->
                                val name = throwable::class.java.simpleName
                                if (name.contains("Cancel", ignoreCase = true)) {
                                    onCancelled()
                                } else {
                                    Log.e(TAG, "Ошибка оплаты RuStore", throwable)
                                    onError(throwable.localizedMessage ?: "Ошибка оплаты через RuStore")
                                }
                            }
                    }

                    is PurchaseAvailabilityResult.Unavailable -> {
                        Log.w(TAG, "Оплата RuStore недоступна", availability.cause)
                        onError("Оплата недоступна. Проверьте, что установлен и выполнен вход в RuStore.")
                    }
                }
            }
            .addOnFailureListener { throwable ->
                Log.e(TAG, "Ошибка проверки доступности оплаты", throwable)
                onError("Не удалось подключиться к RuStore")
            }
    }
}