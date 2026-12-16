package com.nelsul.easylife.feature.houses

import androidx.compose.runtime.Composable
import com.nelsul.easylife.core.House
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.ComingSoon
import com.nelsul.easylife.shared.SheetScaffold

// PLACEHOLDERS with their final signatures, until `:feature:houses` is ported from ios/EasyLife/Features/Houses.

/** Naming and creating a house; the person becomes its owner (iOS `NewHouseView`). Shown as `Route.NewHouse`. */
@Composable
fun NewHouseView() {
	SheetScaffold(t("New house")) { ComingSoon(t("New house")) }
}

/** A house's link, opened: the house, and asking to join it (iOS `JoinView`). Shown as `Route.Join`. */
@Composable
fun JoinView(code: String) {
	SheetScaffold(t("Join a house")) { ComingSoon(code) }
}

/** The owner bringing people in: the link, the requests it brings, and friends to invite (iOS `PeopleView`). Shown as `Route.People`. */
@Composable
fun PeopleView(house: House) {
	SheetScaffold(house.name) { ComingSoon(house.name) }
}
