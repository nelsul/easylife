package com.nelsul.easylife.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.core.ItemCategory
import com.nelsul.easylife.core.ItemIcon
import java.text.Normalizer

/**
 * One of the app's food icons (design/icons, rendered into res/drawable-nodpi as `icon_<name>` by
 * scripts/sync-icons.sh), with its category and its names for search. 1:1 with
 * ios/EasyLife/UI/FoodIcons.swift: add new icons to both.
 */
data class FoodIcon(val name: String, val category: ItemCategory, val pt: String, val en: String) {
	val id: String get() = name

	/** The name in the app's language. */
	val title: String get() = if (AppLanguage.portuguese) pt else en

	/** The picture, or null when the icon isn't rendered yet (run scripts/sync-icons.sh). */
	val image: Int? get() = foodIconImages[name]

	/** Does this icon match a search, in either language, ignoring accents and case? */
	fun matches(query: String): Boolean {
		val q = fold(query)
		return listOf(pt, en, name).any { fold(it).contains(q) }
	}

	companion object {
		/** Lowercase, without accents ("Maçã" → "maca"). */
		fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

		val all: List<FoodIcon> = listOf(
		FoodIcon("tomato", ItemCategory.Produce, "Tomate", "Tomato"),
		FoodIcon("banana", ItemCategory.Produce, "Banana", "Banana"),
		FoodIcon("apple", ItemCategory.Produce, "Maçã", "Apple"),
		FoodIcon("orange", ItemCategory.Produce, "Laranja", "Orange"),
		FoodIcon("lime", ItemCategory.Produce, "Limão", "Lime"),
		FoodIcon("carrot", ItemCategory.Produce, "Cenoura", "Carrot"),
		FoodIcon("lettuce", ItemCategory.Produce, "Alface", "Lettuce"),
		FoodIcon("onion", ItemCategory.Produce, "Cebola", "Onion"),
		FoodIcon("garlic", ItemCategory.Produce, "Alho", "Garlic"),
		FoodIcon("potato", ItemCategory.Produce, "Batata", "Potato"),
		FoodIcon("avocado", ItemCategory.Produce, "Abacate", "Avocado"),
		FoodIcon("strawberry", ItemCategory.Produce, "Morango", "Strawberry"),
		FoodIcon("milk", ItemCategory.DairyEggs, "Leite", "Milk"),
		FoodIcon("eggs", ItemCategory.DairyEggs, "Ovos", "Eggs"),
		FoodIcon("cheese", ItemCategory.DairyEggs, "Queijo", "Cheese"),
		FoodIcon("yogurt", ItemCategory.DairyEggs, "Iogurte", "Yogurt"),
		FoodIcon("butter", ItemCategory.DairyEggs, "Manteiga", "Butter"),
		FoodIcon("chicken", ItemCategory.MeatFish, "Frango", "Chicken"),
		FoodIcon("beef", ItemCategory.MeatFish, "Carne", "Beef"),
		FoodIcon("fish", ItemCategory.MeatFish, "Peixe", "Fish"),
		FoodIcon("rice", ItemCategory.Pantry, "Arroz", "Rice"),
		FoodIcon("beans", ItemCategory.Pantry, "Feijão", "Beans"),
		FoodIcon("pasta", ItemCategory.Pantry, "Macarrão", "Pasta"),
		FoodIcon("bread", ItemCategory.Pantry, "Pão", "Bread"),
		FoodIcon("coffee", ItemCategory.Pantry, "Café", "Coffee"),
		FoodIcon("sugar", ItemCategory.Pantry, "Açúcar", "Sugar"),
		FoodIcon("oil", ItemCategory.Pantry, "Óleo", "Oil"),
		FoodIcon("flour", ItemCategory.Pantry, "Farinha", "Flour"),
		FoodIcon("water", ItemCategory.Drinks, "Água", "Water"),
		FoodIcon("juice", ItemCategory.Drinks, "Suco", "Juice"),
		FoodIcon("detergent", ItemCategory.Cleaning, "Detergente", "Detergent"),
		FoodIcon("sponge", ItemCategory.Cleaning, "Esponja", "Sponge"),
		FoodIcon("toilet_paper", ItemCategory.Hygiene, "Papel higiênico", "Toilet paper"),
		FoodIcon("soap", ItemCategory.Hygiene, "Sabonete", "Soap"),
		FoodIcon("toothpaste", ItemCategory.Hygiene, "Pasta de dente", "Toothpaste"),
		FoodIcon("grape", ItemCategory.Produce, "Uva", "Grape"),
		FoodIcon("pineapple", ItemCategory.Produce, "Abacaxi", "Pineapple"),
		FoodIcon("watermelon", ItemCategory.Produce, "Melancia", "Watermelon"),
		FoodIcon("mango", ItemCategory.Produce, "Manga", "Mango"),
		FoodIcon("papaya", ItemCategory.Produce, "Mamão", "Papaya"),
		FoodIcon("bell_pepper", ItemCategory.Produce, "Pimentão", "Bell pepper"),
		FoodIcon("cucumber", ItemCategory.Produce, "Pepino", "Cucumber"),
		FoodIcon("corn", ItemCategory.Produce, "Milho", "Corn"),
		FoodIcon("broccoli", ItemCategory.Produce, "Brócolis", "Broccoli"),
		FoodIcon("pumpkin", ItemCategory.Produce, "Abóbora", "Pumpkin"),
		FoodIcon("cassava", ItemCategory.Produce, "Mandioca", "Cassava"),
		FoodIcon("cream", ItemCategory.DairyEggs, "Creme de leite", "Cream"),
		FoodIcon("condensed_milk", ItemCategory.DairyEggs, "Leite condensado", "Condensed milk"),
		FoodIcon("pork", ItemCategory.MeatFish, "Carne de porco", "Pork"),
		FoodIcon("sausage", ItemCategory.MeatFish, "Linguiça", "Sausage"),
		FoodIcon("ham", ItemCategory.MeatFish, "Presunto", "Ham"),
		FoodIcon("shrimp", ItemCategory.MeatFish, "Camarão", "Shrimp"),
		FoodIcon("cookies", ItemCategory.Pantry, "Biscoito", "Cookies"),
		FoodIcon("chocolate", ItemCategory.Pantry, "Chocolate", "Chocolate"),
		FoodIcon("tomato_sauce", ItemCategory.Pantry, "Molho de tomate", "Tomato sauce"),
		FoodIcon("salt", ItemCategory.Pantry, "Sal", "Salt"),
		FoodIcon("tea", ItemCategory.Pantry, "Chá", "Tea"),
		FoodIcon("honey", ItemCategory.Pantry, "Mel", "Honey"),
		FoodIcon("cereal", ItemCategory.Pantry, "Cereal", "Cereal"),
		FoodIcon("soda", ItemCategory.Drinks, "Refrigerante", "Soda"),
		FoodIcon("beer", ItemCategory.Drinks, "Cerveja", "Beer"),
		FoodIcon("wine", ItemCategory.Drinks, "Vinho", "Wine"),
		FoodIcon("bleach", ItemCategory.Cleaning, "Água sanitária", "Bleach"),
		FoodIcon("laundry", ItemCategory.Cleaning, "Sabão em pó", "Laundry detergent"),
		FoodIcon("trash_bags", ItemCategory.Cleaning, "Saco de lixo", "Trash bags"),
		FoodIcon("shampoo", ItemCategory.Hygiene, "Xampu", "Shampoo"),
		FoodIcon("toothbrush", ItemCategory.Hygiene, "Escova de dente", "Toothbrush"),
		FoodIcon("diapers", ItemCategory.Hygiene, "Fralda", "Diapers"),
		FoodIcon("box", ItemCategory.Other, "Outros", "Other"),
		)

		fun named(name: String): FoodIcon? = all.firstOrNull { it.name == name }

		/** The icon whose name best fits what the person typed, to fill in a new item. */
		fun suggestion(itemName: String): FoodIcon? {
			// The longest icon name the item's name holds as whole words: "Leite condensado" is
			// condensed milk before milk.
			fun spaced(t: String) = " " + fold(t) + " "
			val item = spaced(itemName)
			all.filter { item.contains(spaced(it.pt)) || item.contains(spaced(it.en)) }
				.maxByOrNull { maxOf(it.pt.length, it.en.length) }
				?.let { return it }
			val words = itemName.split(" ").filter { it.isNotEmpty() }
			val first = words.firstOrNull() ?: return null
			if (first.length < 3) return null
			return all.firstOrNull { it.matches(first) } ?: words.drop(1).firstNotNullOfOrNull { w -> if (w.length >= 3) all.firstOrNull { it.matches(w) } else null }
		}
	}
}

/** The tile behind the category's icons. */
val ItemCategory.tintColor: Dyn
	get() = when (this) {
		ItemCategory.Produce -> Dyn(0xDDF2E6, 0x1E3A2D)
		ItemCategory.DairyEggs, ItemCategory.Drinks -> Dyn(0xDCEBF8, 0x1C2D3C)
		ItemCategory.MeatFish -> Dyn(0xFBE5DA, 0x3A2620)
		ItemCategory.Pantry -> Dyn(0xF4ECDC, 0x332D20)
		ItemCategory.Cleaning, ItemCategory.Hygiene -> Dyn(0xE6EEF0, 0x22302F)
		ItemCategory.Other -> Dyn(0xEEF0EC, 0x262B28)
	}

/** The tile colour behind the category's icons, in the current theme. */
val ItemCategory.tint: Color
	@Composable @ReadOnlyComposable get() = tintColor.current()

/** An item's picture on its category's tile: a food icon, an emoji or the person's photo (iOS `ItemIconView`). */
@Composable
fun ItemIconView(icon: ItemIcon, category: ItemCategory, houseId: String, size: Dp = 40.dp, modifier: Modifier = Modifier) {
	val shape = RoundedCornerShape(size * 0.3f)
	Box(modifier.size(size).background(category.tint, shape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
		val symbol = (icon as? ItemIcon.Symbol)?.let { foodIconImages[it.name] }
		when {
			symbol != null -> Image(painterResource(symbol), null, Modifier.size(size * 0.72f))
			icon is ItemIcon.Emoji -> Text(icon.emoji, fontSize = (size.value * 0.55f).sp)
			icon is ItemIcon.Photo -> HousePhoto(houseId, icon.id, Modifier.size(size).clip(shape))
			else -> Image(painterResource(R.drawable.icon_box), null, Modifier.size(size * 0.6f).alpha(0.6f))
		}
	}
}

/** A photo of the house's (an item's own picture), loaded with the session and cached (iOS `HousePhoto`). */
@Composable
fun HousePhoto(houseId: String, photoId: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
	ApiImage(Photos.itemUrl(photoId, houseId), modifier, contentScale)
}
