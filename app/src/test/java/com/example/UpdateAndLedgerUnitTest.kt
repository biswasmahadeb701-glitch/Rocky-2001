package com.example

import com.example.data.local.OrderEntity
import com.example.data.repository.FinancialLedgerCalculator
import com.example.update.AppUpdateVerifier
import com.example.update.RemoteVersionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateAndLedgerUnitTest {

    @Test
    fun `evaluateUpdate handles upToDate optional and mandatory updates`() {
        val optionalRemote = RemoteVersionInfo(
            versionCode = 2,
            versionName = "1.0.1",
            apkUrl = "https://example.com/v2.apk",
            minSupportedVersionCode = 1,
            forceUpdate = false
        )
        val same = AppUpdateVerifier.evaluateUpdate(optionalRemote, currentVersionCode = 2)
        assertFalse(same.isUpdateAvailable)
        assertFalse(same.isMandatory)

        val optional = AppUpdateVerifier.evaluateUpdate(optionalRemote, currentVersionCode = 1)
        assertTrue(optional.isUpdateAvailable)
        assertFalse(optional.isMandatory)

        val minUnsupported = optionalRemote.copy(versionCode = 4, minSupportedVersionCode = 3)
        val mandatory = AppUpdateVerifier.evaluateUpdate(minUnsupported, currentVersionCode = 2)
        assertTrue(mandatory.isUpdateAvailable)
        assertTrue(mandatory.isMandatory)
    }

    @Test
    fun `computeSha256 produces deterministic 64-char hex digest`() {
        val tmp = File.createTempFile("apk_sha_test", ".bin")
        try {
            tmp.writeText("SubhomBazaar-APK-Test-Payload")
            val digest1 = AppUpdateVerifier.computeSha256(tmp)
            val digest2 = AppUpdateVerifier.computeSha256(tmp)
            assertEquals(64, digest1.length)
            assertEquals(digest1, digest2)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `double-entry ledger balances order tax split refund and csv export`() {
        val order = OrderEntity(
            orderNumber = "MRBS-900101",
            itemsSummary = "1x Royal Jamdani Silk Saree",
            subtotalInr = 2199.0,
            gstAmountInr = 104.71,
            totalAmountInr = 2199.0,
            paymentMethod = "UPI",
            paymentStatus = "VERIFIED_PAID",
            orderStatus = "Confirmed",
            shippingAddress = "Salt Lake, Kolkata 700091",
            gstInvoiceNumber = "GST-90101"
        )
        val entries = FinancialLedgerCalculator.buildOrderJournalEntries(order, resellerMarginTotalInr = 400.0)
        assertTrue(FinancialLedgerCalculator.isBalanced(entries))
        assertEquals(2199.0, entries.filter { it.entryType == "DEBIT" }.sumOf { it.amountInr }, 0.01)
        assertEquals(2199.0, entries.filter { it.entryType == "CREDIT" }.sumOf { it.amountInr }, 0.01)

        val refunds = FinancialLedgerCalculator.buildRefundReversalEntries(order)
        assertTrue(FinancialLedgerCalculator.isBalanced(entries + refunds))

        val csv = FinancialLedgerCalculator.exportCsv(entries + refunds)
        assertTrue(csv.contains("MRBS-900101"))
        assertTrue(csv.contains("TAX_GST"))
        assertTrue(csv.contains("TAX_TCS_TDS"))
        assertTrue(csv.contains("REFUND_PAYABLE"))
    }

    @Test
    fun `health monitor records automatic recoveries and remains healthy`() {
        val before = com.example.util.AppHealthMonitor.snapshot.value.recoveredCount
        com.example.util.AppHealthMonitor.recordRecovered(
            source = "UnitTest",
            issue = "Transient IO error",
            recoveryAction = "Retried safely"
        )
        val after = com.example.util.AppHealthMonitor.snapshot.value
        assertTrue(after.isHealthy)
        assertEquals(before + 1, after.recoveredCount)
        assertTrue(after.lastStatusMessage.contains("Retried safely"))
    }

    @Test
    fun `delete account strings exist in supported locales`() {
        assertEquals("Delete Account & Data", com.example.l10n.AppStrings.get("en", "delete_account"))
        assertTrue(com.example.l10n.AppStrings.get("bn", "delete_account").isNotBlank())
        assertTrue(com.example.l10n.AppStrings.get("hi", "delete_account").isNotBlank())
        assertEquals("Share Product", com.example.l10n.AppStrings.get("en", "dropship_share"))
    }

    @Test
    fun `order ledger with zero margin creates no reseller wallet entry and stays balanced`() {
        val order = OrderEntity(
            orderNumber = "MRBS-900202",
            itemsSummary = "1x Handloom Saree",
            subtotalInr = 1799.0,
            gstAmountInr = 85.67,
            totalAmountInr = 1799.0,
            paymentMethod = "UPI",
            paymentStatus = "VERIFIED_PAID",
            orderStatus = "Confirmed",
            shippingAddress = "Kolkata",
            gstInvoiceNumber = "GST-90202"
        )
        val entries = FinancialLedgerCalculator.buildOrderJournalEntries(order, resellerMarginTotalInr = 0.0)
        assertTrue(FinancialLedgerCalculator.isBalanced(entries))
        assertFalse(entries.any { it.accountType == "RESELLER_WALLET" })
    }

    @Test
    fun `withdrawal ledger creates balanced debit and credit entries and withdraw label exists`() {
        assertEquals("Withdraw", com.example.l10n.AppStrings.get("en", "withdraw"))
        assertEquals("Withdraw", com.example.l10n.AppStrings.get("bn", "withdraw"))

        val entries = FinancialLedgerCalculator.buildWithdrawalEntries(
            amountInr = 500.0,
            destination = "9073858424@upi",
            referenceId = "WD-100001"
        )
        assertEquals(2, entries.size)
        assertTrue(FinancialLedgerCalculator.isBalanced(entries))
        assertEquals(500.0, entries.filter { it.entryType == "DEBIT" }.sumOf { it.amountInr }, 0.01)
        assertEquals(500.0, entries.filter { it.entryType == "CREDIT" }.sumOf { it.amountInr }, 0.01)
    }

    @Test
    fun `social media and video platforms label exists in supported locales`() {
        assertEquals(
            "Social Media & Video Platforms",
            com.example.l10n.AppStrings.get("en", "social_media_platforms")
        )
        assertTrue(com.example.l10n.AppStrings.get("bn", "social_media_platforms").isNotBlank())
        assertTrue(com.example.l10n.AppStrings.get("hi", "social_media_platforms").isNotBlank())
    }

    @Test
    fun `camera search string exists and add_to_cart key is removed`() {
        assertEquals("Camera Search", com.example.l10n.AppStrings.get("en", "camera_search"))
        assertTrue(com.example.l10n.AppStrings.get("bn", "camera_search").isNotBlank())
        assertTrue(com.example.l10n.AppStrings.get("hi", "camera_search").isNotBlank())
        assertEquals("add_to_cart", com.example.l10n.AppStrings.get("en", "add_to_cart"))
        assertEquals("add_to_cart", com.example.l10n.AppStrings.get("bn", "add_to_cart"))
    }

    @Test
    fun `visual product matcher classifies exact, similar, and no match tiers`() {
        val sareeProduct = com.example.data.local.ProductEntity(
            title = "Royal Jamdani Silk Saree",
            description = "Festive crimson saree",
            category = "Sarees",
            supplierName = "Subhom Handloom",
            basePriceInr = 3999.0,
            discountPercent = 45,
            sellingPriceInr = 2199.0,
            defaultMarginInr = 350.0,
            stockQty = 20,
            drawableKey = "saree",
            rating = 4.8,
            reviewCount = 240
        )
        val jewelryProduct = sareeProduct.copy(
            id = 2,
            title = "24K Gold-Plated Bridal Necklace",
            category = "Jewelry",
            drawableKey = "jewelry"
        )
        val magentaVec = com.example.media.VisualFeatureVector(
            bins = DoubleArray(18) { if (it == 14) 0.9 else 0.005 },
            avgBrightness = 0.55,
            warmRatio = 0.05,
            magentaRatio = 0.70,
            darkRatio = 0.10,
            summaryLabel = "Crimson & Magenta Festive Tones"
        )
        val partialGoldVec = com.example.media.VisualFeatureVector(
            bins = DoubleArray(18) { if (it == 1) 0.5 else if (it == 14) 0.35 else 0.01 },
            avgBrightness = 0.65,
            warmRatio = 0.55,
            magentaRatio = 0.15,
            darkRatio = 0.05,
            summaryLabel = "Gold & Warm Zari Tones"
        )
        val orthogonalDarkVec = com.example.media.VisualFeatureVector(
            bins = DoubleArray(18) { if (it == 15) 1.0 else 0.0 },
            avgBrightness = 0.10,
            warmRatio = 0.0,
            magentaRatio = 0.0,
            darkRatio = 0.95,
            summaryLabel = "Classic Dark & Leather Tones"
        )

        val exactResp = com.example.media.VisualProductMatcher.classifyMatchesForTest(
            query = magentaVec,
            candidates = listOf(sareeProduct to magentaVec, jewelryProduct to orthogonalDarkVec)
        )
        assertEquals(com.example.media.VisualMatchTier.EXACT_MATCH, exactResp.tier)
        assertEquals("Royal Jamdani Silk Saree", exactResp.matches.first().product.title)

        val similarResp = com.example.media.VisualProductMatcher.classifyMatchesForTest(
            query = magentaVec,
            candidates = listOf(jewelryProduct to partialGoldVec)
        )
        assertEquals(com.example.media.VisualMatchTier.SIMILAR_MATCH, similarResp.tier)
        assertEquals(1, similarResp.matches.size)

        val noMatchResp = com.example.media.VisualProductMatcher.classifyMatchesForTest(
            query = magentaVec,
            candidates = emptyList()
        )
        assertEquals(com.example.media.VisualMatchTier.NO_MATCH, noMatchResp.tier)
        assertTrue(noMatchResp.matches.isEmpty())
    }

    @Test
    fun `media storage helper infers photo video audio kinds and formats size and duration`() {
        assertEquals(
            com.example.media.MediaKind.PHOTO,
            com.example.media.MediaStorageHelper.inferMediaKind("image/jpeg", "photo.jpg")
        )
        assertEquals(
            com.example.media.MediaKind.VIDEO,
            com.example.media.MediaStorageHelper.inferMediaKind(null, "product_demo.mp4")
        )
        assertEquals(
            com.example.media.MediaKind.AUDIO,
            com.example.media.MediaStorageHelper.inferMediaKind("audio/mp4", "voice_note.m4a")
        )
        assertEquals(
            com.example.media.MediaKind.DOCUMENT,
            com.example.media.MediaStorageHelper.inferMediaKind("application/pdf", "invoice.pdf")
        )
        assertEquals(
            null,
            com.example.media.MediaStorageHelper.inferMediaKind("application/x-msdownload", "installer.exe")
        )
        assertEquals("2.00 MB", com.example.media.MediaStorageHelper.formatFileSize(2L * 1024L * 1024L))
        assertEquals("01:05", com.example.media.MediaStorageHelper.formatDuration(65_000L))
    }

    @Test
    fun `settings media upload options default enabled and uploaded media starts unpublished`() {
        val defaults = com.example.data.local.UserSettingsState()
        assertTrue(defaults.mediaCameraEnabled)
        assertTrue(defaults.mediaGalleryEnabled)
        assertTrue(defaults.mediaFileManagerEnabled)
        assertTrue(defaults.mediaVideoRecordEnabled)
        assertTrue(defaults.mediaAudioRecordEnabled)
        assertFalse(defaults.permCameraRequested)
        assertFalse(defaults.permMicRequested)

        val draftMedia = com.example.data.local.MediaAssetEntity(
            mediaType = "VIDEO",
            fileName = "demo.mp4",
            mimeType = "video/mp4",
            localUri = "file:///tmp/demo.mp4",
            fileSizeBytes = 1024L
        )
        assertFalse(draftMedia.isPublicPublished)
        assertTrue(draftMedia.copy(isPublicPublished = true).isPublicPublished)
    }

    @Test
    fun `resolvePermissionStatus returns Allowed, Denied, and Not Granted accurately`() {
        assertEquals(
            com.example.media.PermissionAccessStatus.ALLOWED,
            com.example.media.resolvePermissionStatus(
                granted = true,
                previouslyRequested = true,
                shouldShowRationale = false
            )
        )
        assertEquals(
            com.example.media.PermissionAccessStatus.NOT_GRANTED,
            com.example.media.resolvePermissionStatus(
                granted = false,
                previouslyRequested = false,
                shouldShowRationale = false
            )
        )
        assertEquals(
            com.example.media.PermissionAccessStatus.DENIED,
            com.example.media.resolvePermissionStatus(
                granted = false,
                previouslyRequested = true,
                shouldShowRationale = false
            )
        )
        assertEquals(
            com.example.media.PermissionAccessStatus.DENIED,
            com.example.media.resolvePermissionStatus(
                granted = false,
                previouslyRequested = false,
                shouldShowRationale = true
            )
        )
    }

    @Test
    fun `product listing validator computes discount price and blocks invalid inputs`() {
        assertEquals("Product Listing", com.example.l10n.AppStrings.get("en", "product_listing"))
        assertEquals("Product Listing", com.example.l10n.AppStrings.get("bn", "product_listing"))

        val valid = com.example.media.ProductListingValidator.validateForPublish(
            name = "Banarasi Silk Saree",
            category = "Sarees & Ethnic",
            description = "Pure silk festive saree",
            priceInput = "2000",
            discountPriceInput = "1500",
            stockInput = "12",
            hasFailedUploads = false
        ) as com.example.media.ProductListingValidation.Valid
        assertEquals(2000.0, valid.pricing.basePriceInr, 0.01)
        assertEquals(1500.0, valid.pricing.sellingPriceInr, 0.01)
        assertEquals(25, valid.pricing.discountPercent)
        assertEquals(12, valid.stockQty)

        val badDiscount = com.example.media.ProductListingValidator.validateForPublish(
            name = "Silk Saree",
            category = "Sarees",
            description = "",
            priceInput = "1000",
            discountPriceInput = "1200",
            stockInput = "5",
            hasFailedUploads = false
        )
        assertTrue(badDiscount is com.example.media.ProductListingValidation.Invalid)

        val failedUpload = com.example.media.ProductListingValidator.validateForPublish(
            name = "Silk Saree",
            category = "Sarees",
            description = "",
            priceInput = "1000",
            discountPriceInput = "",
            stockInput = "5",
            hasFailedUploads = true
        )
        assertTrue(failedUpload is com.example.media.ProductListingValidation.Invalid)
    }

    @Test
    fun `resell calculator computes final resell price validates margin generates unique link and summarizes profit`() {
        assertEquals("Resell", com.example.l10n.AppStrings.get("en", "resell"))
        assertEquals("Resell Dashboard", com.example.l10n.AppStrings.get("en", "resell_dashboard"))

        val breakdown = com.example.data.repository.ResellCalculator.calculateBreakdown(
            originalPriceInr = 500.0,
            profitMarginInr = 100.0
        )
        assertEquals(500.0, breakdown.originalPriceInr, 0.01)
        assertEquals(100.0, breakdown.profitMarginInr, 0.01)
        assertEquals(600.0, breakdown.finalResellPriceInr, 0.01)
        assertEquals(100.0, breakdown.expectedProfitInr, 0.01)
        assertEquals(20, breakdown.marginPercentOfOriginal)

        assertTrue(
            com.example.data.repository.ResellCalculator.validateMarginInput(500.0, "0")
                is com.example.data.repository.MarginValidationResult.Invalid
        )
        assertTrue(
            com.example.data.repository.ResellCalculator.validateMarginInput(500.0, "")
                is com.example.data.repository.MarginValidationResult.Invalid
        )

        val code1 = com.example.data.repository.ResellCalculator.generateUniqueShareCode(1L, 1_700_000_000_100L)
        val code2 = com.example.data.repository.ResellCalculator.generateUniqueShareCode(2L, 1_700_000_000_100L)
        assertFalse(code1 == code2)
        val link = com.example.data.repository.ResellCalculator.buildResellLink("mahadebrajlakshibiswassubhom.com", code1)
        assertEquals("https://mahadebrajlakshibiswassubhom.com/resell/$code1", link)

        val resellProducts = listOf(
            com.example.data.local.ResellProductEntity(
                id = 1L,
                productId = 1L,
                productTitle = "Jamdani Saree",
                productCategory = "Sarees",
                supplierName = "Biswas Heritage Looms",
                originalPriceInr = 500.0,
                profitMarginInr = 100.0,
                finalResellPriceInr = 600.0,
                shareCode = code1,
                resellLink = link,
                isPublished = true
            ),
            com.example.data.local.ResellProductEntity(
                id = 2L,
                productId = 2L,
                productTitle = "Filigree Necklace",
                productCategory = "Jewelry",
                supplierName = "Rajlakshi Studio",
                originalPriceInr = 999.0,
                profitMarginInr = 150.0,
                finalResellPriceInr = 1149.0,
                shareCode = code2,
                resellLink = "https://mahadebrajlakshibiswassubhom.com/resell/$code2",
                isPublished = false
            )
        )
        val resellOrders = listOf(
            com.example.data.local.ResellOrderEntity(
                id = 1L,
                resellProductId = 1L,
                productId = 1L,
                orderNumber = "MRBS-100001",
                productTitle = "Jamdani Saree",
                quantity = 2,
                originalUnitPriceInr = 500.0,
                profitMarginInr = 100.0,
                finalResellUnitPriceInr = 600.0,
                totalProfitInr = 200.0,
                paymentMethod = "UPI",
                orderStatus = "Delivered",
                profitStatus = "CREDITED"
            ),
            com.example.data.local.ResellOrderEntity(
                id = 2L,
                resellProductId = 1L,
                productId = 1L,
                orderNumber = "MRBS-100002",
                productTitle = "Jamdani Saree",
                quantity = 1,
                originalUnitPriceInr = 500.0,
                profitMarginInr = 100.0,
                finalResellUnitPriceInr = 600.0,
                totalProfitInr = 100.0,
                paymentMethod = "COD",
                orderStatus = "Confirmed",
                profitStatus = "PENDING"
            )
        )
        val summary = com.example.data.repository.ResellCalculator.computeDashboardSummary(
            resellProducts = resellProducts,
            resellOrders = resellOrders,
            walletBalanceInr = 200.0
        )
        assertEquals(1, summary.totalResellProducts)
        assertEquals(2, summary.totalOrders)
        assertEquals(1, summary.pendingOrders)
        assertEquals(1, summary.completedOrders)
        assertEquals(200.0, summary.totalEarnedProfitInr, 0.01)
        assertEquals(200.0, summary.availableProfitBalanceInr, 0.01)
        assertEquals(100.0, summary.pendingProfitInr, 0.01)
    }

    @Test
    fun `runtime config validates hex colors, homepage sections, and serializes cleanly`() {
        val defaultCfg = com.example.system.RuntimeAppConfig()
        assertTrue(com.example.system.RuntimeConfigValidator.validate(defaultCfg) is com.example.system.ConfigValidationResult.Valid)

        val blackCfg = defaultCfg.copy(
            themeMode = "CUSTOM",
            customBackgroundHex = "#000000",
            customSurfaceHex = "#121212",
            customPrimaryHex = "#F472D0",
            homepageSectionOrder = listOf(
                com.example.system.HomeSectionId.CATEGORIES,
                com.example.system.HomeSectionId.HERO,
                com.example.system.HomeSectionId.QUICK_ACTIONS,
                com.example.system.HomeSectionId.CATALOG
            )
        )
        assertTrue(com.example.system.RuntimeConfigValidator.validate(blackCfg) is com.example.system.ConfigValidationResult.Valid)
        val roundTripped = com.example.system.RuntimeAppConfig.fromJson(blackCfg.toJson())
        assertEquals("CUSTOM", roundTripped.themeMode)
        assertEquals("#000000", roundTripped.customBackgroundHex)
        assertEquals(com.example.system.HomeSectionId.CATEGORIES, roundTripped.homepageSectionOrder.first())

        val invalidHex = defaultCfg.copy(themeMode = "CUSTOM", customBackgroundHex = "not-a-color")
        assertTrue(com.example.system.RuntimeConfigValidator.validate(invalidHex) is com.example.system.ConfigValidationResult.Invalid)
    }

    @Test
    fun `ai plan mapper applies live runtime theme, layout reorder, button hide, and custom settings option`() {
        val json = """
            {
              "executionScope": "LIVE_RUNTIME",
              "assistantReply": "Switching to pure black AMOLED background and moving categories to top.",
              "changeSummary": "Black background + top categories",
              "safetyNotes": "High-contrast light text preserved",
              "themeMode": "BLACK_AMOLED",
              "customBackgroundHex": "#000000",
              "customSurfaceHex": "#101014",
              "customPrimaryHex": "",
              "moveCategoriesToTop": "TOP",
              "heroBannerState": "UNCHANGED",
              "quickActionsState": "UNCHANGED",
              "categoriesState": "SHOW",
              "resellButtonState": "HIDE",
              "buyNowButtonState": "SHOW",
              "cameraSearchState": "UNCHANGED",
              "voiceSearchState": "UNCHANGED",
              "codPaymentState": "UNCHANGED",
              "onlinePaymentState": "UNCHANGED",
              "homepageBannerTitle": "Midnight Mega Sale",
              "homepageBannerSubtitle": "UNCHANGED",
              "loginHeaderText": "UNCHANGED",
              "loginSubtitleText": "UNCHANGED",
              "addSettingsTitle": "Express Packaging",
              "addSettingsSubtitle": "Enable eco-friendly festive wrapping",
              "codePatchGuidance": ""
            }
        """.trimIndent()
        val plan = com.example.ai.AiPlanMapper.parseCommandPlanJson(json)
        val initial = com.example.system.RuntimeAppConfig()
        val updated = com.example.ai.AiPlanMapper.applyPlanToConfig(plan, initial)

        assertEquals("BLACK_AMOLED", updated.themeMode)
        assertEquals(com.example.system.HomeSectionId.CATEGORIES, updated.homepageSectionOrder.first())
        assertFalse(updated.showResellButton)
        assertTrue(updated.showBuyNowButton)
        assertEquals("Midnight Mega Sale", updated.homepageBannerTitle)
        assertEquals(1, updated.customSettingsOptions.size)
        assertEquals("Express Packaging", updated.customSettingsOptions.first().title)

        val diffs = com.example.system.RuntimeConfigValidator.describeDiff(initial, updated)
        assertTrue(diffs.any { it.contains("BLACK_AMOLED") })
        assertTrue(diffs.any { it.contains("Hide Resell Button") })
        assertTrue(diffs.any { it.contains("Express Packaging") })
    }

    @Test
    fun `self healing verification detects broken invariants and passes clean state`() {
        val cleanCfg = com.example.system.RuntimeAppConfig()
        val passReport = com.example.system.SelfHealingEngine.verifySystemInvariants(
            config = cleanCfg,
            ledgerEntries = emptyList(),
            resellProducts = emptyList(),
            updateFeedUrl = AppUpdateVerifier.DEFAULT_VERSION_JSON_URL,
            codEnabled = true,
            onlinePaymentEnabled = true
        )
        assertTrue(passReport.allPassed)
        assertEquals(5, passReport.checks.size)

        val failReport = com.example.system.SelfHealingEngine.verifySystemInvariants(
            config = cleanCfg.copy(themeMode = "INVALID_MODE"),
            ledgerEntries = emptyList(),
            resellProducts = emptyList(),
            updateFeedUrl = "http://insecure.example.com/version.json",
            codEnabled = false,
            onlinePaymentEnabled = false
        )
        assertFalse(failReport.allPassed)
        assertEquals(3, failReport.checks.count { !it.passed })
    }

    @Test
    fun `partner display formatter replaces legacy name and separates pin codes from All India`() {
        assertEquals(
            "Mahadev Rajlaxmi Biswas",
            com.example.util.PartnerDisplayFormatter.normalizePartnerName("Subhom Express Kolkata")
        )
        assertEquals(
            "Mahadev Rajlaxmi Biswas",
            com.example.util.PartnerDisplayFormatter.normalizePartnerName("  subhom express kolkata ")
        )
        assertEquals(
            "Mahadev Rajlaxmi Biswas",
            com.example.util.PartnerDisplayFormatter.normalizePartnerName("")
        )
        assertEquals(
            "Custom Partner",
            com.example.util.PartnerDisplayFormatter.normalizePartnerName("Custom Partner")
        )
        assertEquals(
            "700001, 700091, 711101",
            com.example.util.PartnerDisplayFormatter.extractPinCodes("700001, 700091, 711101, All India")
        )
        assertTrue(
            com.example.util.PartnerDisplayFormatter.shouldShowAllIndia("700001, 700091, 711101, All India")
        )
        assertFalse(
            com.example.util.PartnerDisplayFormatter.shouldShowAllIndia("700001, 700091")
        )
    }

    @Test
    fun `partner payout helpers normalize IFSC filter account digits and validate inputs`() {
        assertEquals(
            "SBIN0001234",
            com.example.util.PartnerDisplayFormatter.normalizeIfsc("sbin-0001 234xyz")
        )
        assertEquals(
            "123456789012",
            com.example.util.PartnerDisplayFormatter.filterBankAccountDigits("1234-5678 9012ab")
        )
        assertEquals(
            null,
            com.example.util.PartnerDisplayFormatter.validatePayoutDetails(
                upiId = "",
                ifscCode = "",
                bankAccountNumber = ""
            )
        )
        assertEquals(
            null,
            com.example.util.PartnerDisplayFormatter.validatePayoutDetails(
                upiId = "partner.name@oksbi",
                ifscCode = "sbin0001234",
                bankAccountNumber = "123456789012"
            )
        )
        assertTrue(
            com.example.util.PartnerDisplayFormatter.validatePayoutDetails(
                upiId = "invalid-upi",
                ifscCode = "",
                bankAccountNumber = ""
            ) != null
        )
        assertTrue(
            com.example.util.PartnerDisplayFormatter.validatePayoutDetails(
                upiId = "",
                ifscCode = "SBIN1234",
                bankAccountNumber = ""
            ) != null
        )
        assertTrue(
            com.example.util.PartnerDisplayFormatter.validatePayoutDetails(
                upiId = "",
                ifscCode = "",
                bankAccountNumber = "12345"
            ) != null
        )
    }

    @Test
    fun `url routing helper detects whatsapp links and keeps internal website links in webview`() {
        val internalHost = "mahadebrajlakshibiswassubhom.com"
        assertTrue(com.example.util.UrlRoutingHelper.isWhatsAppUrl("https://wa.me/919073858424?text=Hello"))
        assertTrue(com.example.util.UrlRoutingHelper.isWhatsAppUrl("whatsapp://send?phone=919073858424"))
        assertTrue(com.example.util.UrlRoutingHelper.isWhatsAppUrl("https://api.whatsapp.com/send?phone=919073858424"))
        assertTrue(com.example.util.UrlRoutingHelper.isWhatsAppUrl("wa.me/919073858424"))
        assertFalse(com.example.util.UrlRoutingHelper.isWhatsAppUrl("https://mahadebrajlakshibiswassubhom.com/shop"))

        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.WHATSAPP,
            com.example.util.UrlRoutingHelper.classifyUrl("https://wa.me/919073858424", internalHost)
        )
        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.WHATSAPP,
            com.example.util.UrlRoutingHelper.classifyUrl("whatsapp://send?text=Hi", internalHost)
        )
        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.WHATSAPP,
            com.example.util.UrlRoutingHelper.classifyUrl("https://api.whatsapp.com/send?phone=919073858424", internalHost)
        )
        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.INTERNAL_WEBVIEW,
            com.example.util.UrlRoutingHelper.classifyUrl("https://www.mahadebrajlakshibiswassubhom.com/products", internalHost)
        )
        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.INTERNAL_WEBVIEW,
            com.example.util.UrlRoutingHelper.classifyUrl("https://shop.mahadebrajlakshibiswassubhom.com", internalHost, keepHttpInWebView = false)
        )
        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.PHONE,
            com.example.util.UrlRoutingHelper.classifyUrl("tel:9073858424", internalHost)
        )
        assertEquals(
            com.example.util.UrlRoutingHelper.UrlDestination.EMAIL,
            com.example.util.UrlRoutingHelper.classifyUrl("mailto:test@example.com", internalHost)
        )
        assertEquals(
            "https://mahadebrajlakshibiswassubhom.com",
            com.example.util.UrlRoutingHelper.normalizeWebsiteUrl("mahadebrajlakshibiswassubhom.com")
        )
        assertEquals(
            "919073858424",
            com.example.util.UrlRoutingHelper.normalizeWhatsAppPhone("9073858424")
        )
        assertEquals(
            "whatsapp://send?phone=919073858424&text=Hello%20World",
            com.example.util.UrlRoutingHelper.buildWhatsAppDeepLink("https://wa.me/9073858424?text=Hello+World")
        )
        assertEquals(
            "whatsapp://send?phone=919073858424&text=Hi%20there",
            com.example.util.UrlRoutingHelper.buildWhatsAppDeepLink("https://api.whatsapp.com/send?phone=919073858424&text=Hi+there")
        )
        assertEquals(
            null,
            com.example.util.UrlRoutingHelper.buildWhatsAppDeepLink("https://chat.whatsapp.com/InviteCode123")
        )
        assertEquals(
            "https://wa.me/919073858424?text=Hello%20World",
            com.example.util.UrlRoutingHelper.buildWhatsAppWebUrl("whatsapp://send?phone=919073858424&text=Hello+World")
        )
    }
}

