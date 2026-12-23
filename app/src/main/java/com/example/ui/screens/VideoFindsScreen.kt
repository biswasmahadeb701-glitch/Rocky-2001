package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ProductEntity
import com.example.ui.components.MediaAssetPreviewStrip
import com.example.ui.components.MediaUploadStudioCard
import com.example.ui.components.ProductVisual
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.DeviceActions

data class VideoFindItem(
    val id: String,
    val title: String,
    val platform: String,
    val videoUrl: String,
    val initialViews: Int,
    val avgWatchSec: Int,
    val isLive: Boolean,
    val productIndex: Int
)

@Composable
fun VideoFindsScreen(
    viewModel: MainViewModel,
    onOpenProductDetail: (Long) -> Unit
) {
    val context = LocalContext.current
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val uploadedMedia by viewModel.mediaAssets.collectAsStateWithLifecycle()
    val publicMedia by viewModel.publicMediaAssets.collectAsStateWithLifecycle()
    var showMediaStudio by remember { mutableStateOf(false) }

    val videoItems = remember {
        listOf(
            VideoFindItem(
                id = "vf1",
                title = "LIVE SALE: Bengali Jamdani Silk Saree Draping & Zari Close-up",
                platform = "YouTube Live",
                videoUrl = "https://www.youtube.com/results?search_query=bengali+jamdani+silk+saree",
                initialViews = 1840,
                avgWatchSec = 142,
                isLive = true,
                productIndex = 0
            ),
            VideoFindItem(
                id = "vf2",
                title = "Bridal Gold Filigree Necklace Showcase — Festival Special Offer",
                platform = "Facebook Video",
                videoUrl = "https://www.facebook.com/",
                initialViews = 920,
                avgWatchSec = 98,
                isLive = false,
                productIndex = 1
            ),
            VideoFindItem(
                id = "vf3",
                title = "Festive Combo Unboxing: Silk, Jewelry & Gift Sets",
                platform = "Instagram Reels",
                videoUrl = "https://www.instagram.com/",
                initialViews = 1310,
                avgWatchSec = 76,
                isLive = true,
                productIndex = 2
            )
        )
    }

    val viewCounts = remember { mutableStateMapOf<String, Int>() }
    val watchSeconds = remember { mutableStateMapOf<String, Int>() }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundSoft)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Video Finds & Live Selling", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "Watch demos, track engagement & shop pinned Live Sale items",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Surface(color = FestiveCrimson, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                "LIVE",
                                color = FestiveGold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Social Channels Row (uses saved links from Account Settings)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SocialChannelChip("YouTube") {
                            DeviceActions.openSocialLink(context, settings.youtubeUrl, "https://www.youtube.com/")
                        }
                        SocialChannelChip("Facebook") {
                            DeviceActions.openSocialLink(context, settings.facebookUrl, "https://www.facebook.com/")
                        }
                        SocialChannelChip("Instagram") {
                            DeviceActions.openSocialLink(context, settings.instagramUrl, "https://www.instagram.com/")
                        }
                        SocialChannelChip("Telegram") {
                            DeviceActions.openSocialLink(context, settings.telegramUrl, "https://t.me/")
                        }
                        SocialChannelChip("X") {
                            DeviceActions.openSocialLink(context, settings.xTwitterUrl, "https://x.com/")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = { showMediaStudio = !showMediaStudio },
                        border = BorderStroke(1.dp, MagentaPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("video_finds_upload_media_btn")
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = MagentaPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (showMediaStudio) "Hide Media Upload Studio" else "Upload Photo, Video & Audio",
                            color = MagentaPrimary
                        )
                    }
                }
            }
        }

        if (showMediaStudio) {
            item {
                MediaUploadStudioCard(
                    assets = uploadedMedia,
                    onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced) },
                    onStageRecordedAudio = { viewModel.stageRecordedAudio(it) },
                    onUploadAll = { viewModel.uploadAllQueuedMedia() },
                    onCancelUpload = { viewModel.cancelMediaUpload(it) },
                    onRetryUpload = { viewModel.retryMediaUpload(it) },
                    onReplaceAsset = { id, newUri -> viewModel.replaceMediaAsset(id, newUri) },
                    onDeleteAsset = { viewModel.deleteMediaAsset(it) },
                    onShowMessage = { viewModel.emitToast(it) },
                    cameraEnabled = settings.mediaCameraEnabled,
                    galleryEnabled = settings.mediaGalleryEnabled,
                    fileManagerEnabled = settings.mediaFileManagerEnabled,
                    videoRecordEnabled = settings.mediaVideoRecordEnabled,
                    audioRecordEnabled = settings.mediaAudioRecordEnabled,
                    onConfirmPublishPublicly = { ids -> viewModel.confirmPublishMediaPublicly(ids) }
                )
            }
        }

        if (publicMedia.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("public_media_showcase_card")
                ) {
                    Box(modifier = Modifier.padding(14.dp)) {
                        MediaAssetPreviewStrip(
                            assets = publicMedia,
                            title = "Public Community Videos, Photos & Audio (${publicMedia.size})"
                        )
                    }
                }
            }
        }

        items(videoItems, key = { it.id }) { item ->
            val pinnedProduct: ProductEntity? = products.getOrNull(item.productIndex)
            val totalViews = item.initialViews + (viewCounts[item.id] ?: 0)
            val totalWatch = item.avgWatchSec + (watchSeconds[item.id] ?: 0)

            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                    ) {
                        if (pinnedProduct != null) {
                            ProductVisual(
                                drawableKey = pinnedProduct.drawableKey,
                                customImageUri = pinnedProduct.customImageUri,
                                contentDescription = item.title,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f))
                        )
                        Surface(
                            color = if (item.isLive) FestiveCrimson else Color.Black.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = if (item.isLive) "LIVE • ${item.platform}" else item.platform,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        FilledIconButton(
                            onClick = {
                                viewCounts[item.id] = (viewCounts[item.id] ?: 0) + 1
                                watchSeconds[item.id] = (watchSeconds[item.id] ?: 0) + 15
                                val customUrl = when {
                                    item.platform.contains("YouTube", ignoreCase = true) -> settings.youtubeUrl
                                    item.platform.contains("Facebook", ignoreCase = true) -> settings.facebookUrl
                                    item.platform.contains("Instagram", ignoreCase = true) -> settings.instagramUrl
                                    else -> ""
                                }
                                DeviceActions.openSocialLink(context, customUrl, item.videoUrl)
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(56.dp)
                                .testTag("play_video_${item.id}")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Watch Video", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }

                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("👁 $totalViews views", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Text("⏱ ${totalWatch}s avg watch", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }

                        if (pinnedProduct != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = MagentaLightContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Pinned Product", style = MaterialTheme.typography.labelSmall, color = MagentaPrimary)
                                        Text(pinnedProduct.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text("₹${pinnedProduct.sellingPriceInr.toInt()} (${pinnedProduct.discountPercent}% OFF)", fontWeight = FontWeight.Bold, color = TextPrimary)
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.markViewed(pinnedProduct)
                                            onOpenProductDetail(pinnedProduct.id)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                                    ) {
                                        Text("Shop")
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    pinnedProduct?.let {
                                        viewModel.shareProduct(it)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share Video")
                            }
                            OutlinedButton(
                                onClick = {
                                    DeviceActions.openWhatsAppLink(
                                        context,
                                        settings.whatsappUrl,
                                        settings.businessPhone,
                                        "Live Inquiry about: ${item.title}"
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Live Chat")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.SocialChannelChip(name: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.weight(1f)
    ) {
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
