package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.data.local.SupplierProfileEntity
import com.example.data.repository.GstRegistrationValidator
import com.example.data.repository.GstUserCategory
import com.example.data.repository.GstValidationResult
import com.example.ui.theme.*

/**
 * Responsive GST Registration section supporting:
 * 1. Businessman -> mandatory 15-digit GST Number (GSTIN)
 * 2. Student -> mandatory Enrolment ID
 */
@Composable
fun GstRegistrationCard(
    supplier: SupplierProfileEntity?,
    onSave: (category: GstUserCategory, gstin: String, enrolmentId: String) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "GST Number"
) {
    val initialCategory = remember(supplier?.hasGst, supplier?.gstin, supplier?.enrolmentId) {
        GstUserCategory.fromSupplier(
            hasGst = supplier?.hasGst ?: true,
            gstin = supplier?.gstin.orEmpty(),
            enrolmentId = supplier?.enrolmentId.orEmpty()
        )
    }

    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var gstinInput by remember(supplier?.gstin) { mutableStateOf(supplier?.gstin.orEmpty()) }
    var enrolmentInput by remember(supplier?.enrolmentId) { mutableStateOf(supplier?.enrolmentId.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val summaryText = remember(supplier?.hasGst, supplier?.gstin, supplier?.enrolmentId) {
        GstRegistrationValidator.formatSummary(
            hasGst = supplier?.hasGst ?: true,
            gstin = supplier?.gstin.orEmpty(),
            enrolmentId = supplier?.enrolmentId.orEmpty()
        )
    }
    val isSaved = summaryText != "Not provided"

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("gst_registration_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MagentaLightContainer)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Receipt,
                        contentDescription = title,
                        tint = MagentaPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSaved) SuccessGreen else TextSecondary
                    )
                }
                if (isSaved) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "GST details saved",
                        tint = SuccessGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = "Select Category *",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                GstCategoryOptionCard(
                    icon = Icons.Outlined.Business,
                    label = "Businessman",
                    selected = selectedCategory == GstUserCategory.BUSINESSMAN,
                    onClick = {
                        selectedCategory = GstUserCategory.BUSINESSMAN
                        errorMsg = null
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "gst_category_businessman"
                )
                GstCategoryOptionCard(
                    icon = Icons.Outlined.School,
                    label = "Student",
                    selected = selectedCategory == GstUserCategory.STUDENT,
                    onClick = {
                        selectedCategory = GstUserCategory.STUDENT
                        errorMsg = null
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "gst_category_student"
                )
            }

            AnimatedVisibility(visible = selectedCategory == GstUserCategory.BUSINESSMAN) {
                OutlinedTextField(
                    value = gstinInput,
                    onValueChange = { raw ->
                        gstinInput = GstRegistrationValidator.normalizeGstin(raw)
                        errorMsg = null
                    },
                    label = { Text("GST Number *") },
                    placeholder = { Text("e.g., 19AABCM1234F1Z5") },
                    leadingIcon = { Icon(Icons.Outlined.Receipt, contentDescription = null) },
                    isError = errorMsg != null,
                    supportingText = {
                        Text(
                            text = errorMsg ?: "${gstinInput.length}/15 characters • Mandatory for registered business owners",
                            color = if (errorMsg != null) ErrorRed else TextSecondary
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gst_number_input")
                )
            }

            AnimatedVisibility(visible = selectedCategory == GstUserCategory.STUDENT) {
                OutlinedTextField(
                    value = enrolmentInput,
                    onValueChange = { raw ->
                        enrolmentInput = GstRegistrationValidator.sanitizeEnrolmentId(raw)
                        errorMsg = null
                    },
                    label = { Text("Enrolment ID *") },
                    placeholder = { Text("Enter your student Enrolment ID") },
                    leadingIcon = { Icon(Icons.Outlined.School, contentDescription = null) },
                    isError = errorMsg != null,
                    supportingText = {
                        Text(
                            text = errorMsg ?: "Mandatory for student accounts (min 4 characters)",
                            color = if (errorMsg != null) ErrorRed else TextSecondary
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gst_enrolment_id_input")
                )
            }

            Button(
                onClick = {
                    when (val result = GstRegistrationValidator.validate(selectedCategory, gstinInput, enrolmentInput)) {
                        is GstValidationResult.Invalid -> {
                            errorMsg = result.fieldError
                        }
                        is GstValidationResult.Valid -> {
                            errorMsg = null
                            onSave(result.category, result.gstin, result.enrolmentId)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("gst_save_btn")
            ) {
                Text("Save GST Details", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun GstCategoryOptionCard(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    Surface(
        color = if (selected) MagentaLightContainer else BackgroundSoft,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MagentaPrimary else CardBorder
        ),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MagentaPrimary else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MagentaPrimary else TextPrimary,
                maxLines = 1
            )
        }
    }
}
