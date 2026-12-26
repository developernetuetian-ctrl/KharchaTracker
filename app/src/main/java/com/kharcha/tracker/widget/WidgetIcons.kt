package com.kharcha.tracker.widget

import com.kharcha.tracker.R

/** Icons selectable per reminder; `key` is what is stored in the database. */
class WidgetIcon(val key: String, val label: String, val drawable: Int)

object WidgetIcons {
    val all = listOf(
        WidgetIcon("milk", "Feeder", R.drawable.ic_w_milk),
        WidgetIcon("flame", "Stove gas", R.drawable.ic_w_flame),
        WidgetIcon("shirt", "Garments", R.drawable.ic_w_shirt),
        WidgetIcon("dinner", "Dinner", R.drawable.ic_w_dinner),
        WidgetIcon("store", "Shop", R.drawable.ic_w_store),
        WidgetIcon("cart", "Groceries", R.drawable.ic_w_cart),
        WidgetIcon("home", "Home", R.drawable.ic_w_home),
        WidgetIcon("school", "Education", R.drawable.ic_w_school),
        WidgetIcon("people", "Family", R.drawable.ic_w_people),
        WidgetIcon("bolt", "Utilities", R.drawable.ic_w_bolt),
        WidgetIcon("wifi", "Internet", R.drawable.ic_w_wifi),
        WidgetIcon("phone", "Phone", R.drawable.ic_w_phone),
        WidgetIcon("car", "Transport", R.drawable.ic_w_car),
        WidgetIcon("bank", "Bank", R.drawable.ic_w_bank),
        WidgetIcon("category", "Other", R.drawable.ic_w_category),
    )
    fun byKey(key: String?) = all.firstOrNull { it.key == key }

    /** Fallback when the user picked nothing: derive from the category's icon name. */
    fun forCategory(icon: String?): Int = when (icon) {
        "bolt" -> R.drawable.ic_w_bolt; "home" -> R.drawable.ic_w_home; "shopping_cart" -> R.drawable.ic_w_cart
        "school" -> R.drawable.ic_w_school; "family" -> R.drawable.ic_w_people; "smartphone" -> R.drawable.ic_w_phone
        "directions_car" -> R.drawable.ic_w_car; "account_balance" -> R.drawable.ic_w_bank; else -> R.drawable.ic_w_category
    }
}
