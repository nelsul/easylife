package com.nelsul.easylife.feature.receipts

import androidx.compose.runtime.Composable
import com.nelsul.easylife.core.ReceiptDraft
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.ComingSoon
import com.nelsul.easylife.shared.HouseStore
import com.nelsul.easylife.shared.SheetScaffold

// PLACEHOLDERS with their final signatures, until `:feature:receipts` is ported from ios/EasyLife/Features/Receipts.

/** Reading a receipt: a photo or its NFC-e QR code, then the review (iOS `ReceiptScanner`). Shown as `Route.ReceiptScanner`. */
@Composable
fun ReceiptScanner(store: HouseStore) {
	SheetScaffold(t("Read a receipt")) { ComingSoon(t("Read a receipt")) }
}

/** Reviewing a read receipt, then confirming or discarding it (iOS `ReceiptReview`). [done] runs when it's settled. */
@Composable
fun ReceiptReview(store: HouseStore, draft: ReceiptDraft, done: () -> Unit) {
	SheetScaffold(draft.market.name) { ComingSoon(draft.market.name) }
}

/** The month's spending, prices by market, each product's history and the purchases (iOS `PricesView`). Shown as `Route.Prices`. */
@Composable
fun PricesView(store: HouseStore) {
	SheetScaffold(t("Prices")) { ComingSoon(t("Prices")) }
}
