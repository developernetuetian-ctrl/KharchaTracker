package com.kharcha.tracker.data

import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.CategoryKind
import com.kharcha.tracker.data.db.SubCategoryEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Default expense heads from the spec. All editable later (Stage 2 UI). */
@Singleton
class DefaultsSeeder @Inject constructor(private val db: AppDatabase) {

    private data class Head(val name: String, val color: Long, val icon: String, val subs: List<String>, val kind: CategoryKind = CategoryKind.EXPENSE)

    private val heads = listOf(
        Head("Groceries", 0xFF4CAF50, "shopping_cart", listOf("Supermarket", "Bulk groceries", "Milk")),
        Head("Household Expenses (Cash)", 0xFF8D6E63, "home", listOf("Maid", "Vegetables", "Repairs", "Other cash")),
        Head("Education", 0xFF3F51B5, "school", listOf("School fees", "School supplies", "Books")),
        Head("Family & Personal", 0xFFE91E63, "family", listOf("Clothing", "Kids' toys", "Family support", "Gifts")),
        Head("Debt & Financial", 0xFF607D8B, "account_balance", listOf("Loan repayment", "Installments", "Bank charges", "Taxes")),
        Head("Mobile & Online", 0xFF00BCD4, "smartphone", listOf("Mobile reload", "Online shopping", "Easypaisa/wallet spending")),
        Head("Utilities", 0xFFFFC107, "bolt", listOf("Electricity", "Gas", "Water", "Phone/Internet")),
        Head("Transport", 0xFFFF5722, "directions_car", listOf("Fuel", "Ride-hailing", "Parking", "Repairs")),
        Head("Health", 0xFFF44336, "medical_services", listOf("Medicine", "Doctor", "Lab tests", "Insurance")),
        Head("Entertainment & Subscriptions", 0xFF9C27B0, "movie", emptyList()),
        Head("Charity & Donations", 0xFF009688, "volunteer_activism", emptyList()),
        Head("Savings & Investments", 0xFF2E7D32, "savings", emptyList()),
        Head("Miscellaneous", 0xFF9E9E9E, "category", emptyList()),
        Head("Own Transfer", 0xFF78909C, "swap_horiz", emptyList(), CategoryKind.OWN_TRANSFER),
    )

    suspend fun seedIfEmpty() {
        val dao = db.categoryDao()
        if (dao.count() > 0) return
        heads.forEachIndexed { i, h ->
            val id = dao.insertCategory(CategoryEntity(name = h.name, colorArgb = h.color, icon = h.icon, sortOrder = i, kind = h.kind))
            if (h.subs.isNotEmpty()) {
                dao.insertSubCategories(h.subs.mapIndexed { j, s -> SubCategoryEntity(categoryId = id, name = s, sortOrder = j) })
            }
        }
    }
}
