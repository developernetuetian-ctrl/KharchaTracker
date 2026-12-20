package com.kharcha.tracker

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.kharcha.parser.BankParsers
import com.kharcha.tracker.data.db.CategoryEntity
import com.kharcha.tracker.data.db.SenderConfigEntity
import com.kharcha.tracker.data.db.TxStatus
import com.kharcha.tracker.di.AppEntryPoint
import com.kharcha.tracker.sms.IngestOutcome
import com.kharcha.tracker.sms.IngestSource
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * End to end: SMS in -> pending notification -> tap a head button in the shade -> transaction categorized.
 * Run on a device/emulator with `./gradlew connectedDebugAndroidTest`. It wipes the app's database.
 */
@RunWith(AndroidJUnit4::class)
class NotificationCategorizeTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instr)
    private val ep get() = EntryPointAccessors.fromApplication(ctx, AppEntryPoint::class.java)

    @Test
    fun tappingHeadButtonInNotificationCategorizesTransaction() = runBlocking {
        if (Build.VERSION.SDK_INT >= 33) instr.uiAutomation.grantRuntimePermission(ctx.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val db = ep.db()
        db.clearAllTables()
        val groceries = db.categoryDao().insertCategory(CategoryEntity(name = "Groceries", colorArgb = 0xFF4CAF50, icon = "shopping_cart", sortOrder = 0))
        db.categoryDao().insertCategory(CategoryEntity(name = "Education", colorArgb = 0xFF3F51B5, icon = "school", sortOrder = 1))
        db.senderConfigDao().upsert(SenderConfigEntity(senderId = "TESTBANK", senderKey = "testbank", parserId = BankParsers.GENERIC_PK))

        val outcome = ep.ingestor().ingest(
            "TESTBANK", "Dear Client, PKR 1581.00 paid on 28-11-26 using Debit Card no. ending with 4702",
            System.currentTimeMillis(), IngestSource.MANUAL_TEST,
        )
        val txId = (outcome as IngestOutcome.Saved).transactionId
        assertEquals(TxStatus.PENDING, db.transactionDao().getWithRaw(txId)!!.tx.status)

        device.openNotification()
        val button = device.wait(Until.findObject(By.text(Pattern.compile("Groceries", Pattern.CASE_INSENSITIVE))), 8_000)
        assertNotNull("quick-action button for the top head not found in the notification shade", button)
        button.click()

        var tx = db.transactionDao().getWithRaw(txId)!!.tx
        repeat(20) { if (tx.status != TxStatus.CATEGORIZED) { Thread.sleep(250); tx = db.transactionDao().getWithRaw(txId)!!.tx } }
        assertEquals(TxStatus.CATEGORIZED, tx.status)
        assertEquals(groceries, tx.categoryId)
        assertTrue(tx.amountMinor == 158100L)
        device.pressHome()
    }
}
