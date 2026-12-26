package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.data.local.SupplierProfileEntity
import com.example.data.repository.GstRegistrationValidator
import com.example.data.repository.GstUserCategory
import com.example.data.repository.GstValidationResult
import com.example.ui.theme.*

/**
 * Redesigned GST Registration panel (English only — zero Bengali text):
 * 1. Header: "GST Registration" with receipt icon & dynamic status summary
 * 2. "Select Category *"
 *    - ONLY "Business (Male / Female)" selection box at top (no separate Student box at top/left)
 *    - Subtitle: "Male & Female"
 * 3. Required Business fields:
 *    - GST Holder Name *
 *    - GST Number *
 * 4. Below GST fields:
 *    - "Student (Male / Female)" selection box
 *    - Subtitle: "All Students (Male & Female)"
 * 5. Required Student fields:
 *    - Student Name *
 *    - Enrolment ID *
 * 6. "Save GST Registration" button fixed at the bottom (supports scrollable form body when used in dialog).
 */
@Composable
fun GstRegistrationCard(
    supplier: SupplierProfileEntity?,
    onSave: (category: GstUserCategory, holderName: String, gstin: String, enrolmentId: String) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "GST Registration",
    fixedBottomSaveButton: Boolean = false
) {
    val savedCategory = remember(supplier?.hasGst, supplier?.gstin, supplier?.enrolmentId) {
        GstUserCategory.fromSupplier(
            hasGst = supplier?.hasGst ?: true,
            gstin = supplier?.gstin.orEmpty(),
            enrolmentId = supplier?.enrolmentId.orEmpty()
        )
    }

    var selectedCategory by remember(savedCategory) { mutableStateOf(savedCategory) }

    var gstHolderNameInput by remember(supplier?.supplierName, savedCategory) {
        mutableStateOf(
            if (savedCategory == GstUserCategory.BUSINESSMAN) supplier?.supplierName.orEmpty() else ""
        )
    }
    var gstinInput by remember(supplier?.gstin) { mutableStateOf(supplier?.gstin.orEmpty()) }

    var studentNameInput by remember(supplier?.supplierName, savedCategory) {
        mutableStateOf(
            if (savedCategory == GstUserCategory.STUDENT) supplier?.supplierName.orEmpty() else ""
        )
    }
    var enrolmentInput by remember(supplier?.enrolmentId) { mutableStateOf(supplier?.enrolmentId.orEmpty()) }

    var gstHolderError by remember { mutableStateOf<String?>(null) }
    var gstNumberError by remember { mutableStateOf<String?>(null) }
    var studentNameError by remember { mutableStateOf<String?>(null) }
    var enrolmentError by remember { mutableStateOf<String?>(null) }

    val summaryText = remember(
        supplier?.hasGst,
        supplier?.gstin,
        supplier?.enrolmentId,
        supplier?.supplierName
    ) {
        GstRegistrationValidator.formatSummary(
            hasGst = supplier?.hasGst ?: true,
            gstin = supplier?.gstin.orEmpty(),
            enrolmentId = supplier?.enrolmentId.orEmpty(),
            holderName = supplier?.supplierName.orEmpty()
        )
    }
    val isSaved = remember(supplier?.gstin, supplier?.enrolmentId) {
        supplier?.gstin.orEmpty().isNotBlank() || supplier?.enrolmentId.orEmpty().isNotBlank()
    }

    val fieldShape = RoundedCornerShape(12.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MagentaPrimary,
        unfocusedBorderColor = CardBorder,
        focusedLabelColor = MagentaPrimary,
        cursorColor = MagentaPrimary,
        errorBorderColor = ErrorRed,
        errorLabelColor = ErrorRed
    )

    val handleSaveClick: () -> Unit = {
        gstHolderError = null
        gstNumberError = null
        studentNameError = null
        enrolmentError = null

        val activeName = if (selectedCategory == GstUserCategory.BUSINESSMAN) {
            gstHolderNameInput
        } else {
            studentNameInput
        }
        when (
            val result = GstRegistrationValidator.validateWithRequiredName(
                category = selectedCategory,
                holderNameInput = activeName,
                gstinInput = if (selectedCategory == GstUserCategory.BUSINESSMAN) gstinInput else "",
                enrolmentIdInput = if (selectedCategory == GstUserCategory.STUDENT) enrolmentInput else ""
            )
        ) {
            is GstValidationResult.Invalid -> {
                if (selectedCategory == GstUserCategory.BUSINESSMAN) {
                    if (result.field == "name") gstHolderError = result.fieldError
                    else gstNumberError = result.fieldError
                } else {
                    if (result.field == "name") studentNameError = result.fieldError
                    else enrolmentError = result.fieldError
                }
            }
            is GstValidationResult.Valid -> {
                onSave(result.category, result.holderName, result.gstin, result.enrolmentId)
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("gst_registration_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val formBodyModifier = if (fixedBottomSaveButton) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)
            }
            Column(
                modifier = formBodyModifier,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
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
                        Surface(
                            color = SuccessContainer,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "GST details saved",
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SuccessGreen
                                )
                            }
                        }
                    }
                }

                // Category label + ONLY Business (Male / Female) selection box at top
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Select Category *",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    GstCategoryOptionButton(
                        icon = Icons.Outlined.Business,
                        label = "Business (Male / Female)",
                        selected = selectedCategory == GstUserCategory.BUSINESSMAN,
                        onClick = {
                            selectedCategory = GstUserCategory.BUSINESSMAN
                            gstHolderError = null
                            gstNumberError = null
                            studentNameError = null
                            enrolmentError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "gst_category_businessman"
                    )
                    Text(
                        text = "Male & Female",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                // Business required fields
                OutlinedTextField(
                    value = gstHolderNameInput,
                    onValueChange = { raw ->
                        gstHolderNameInput = GstRegistrationValidator.sanitizeHolderName(raw)
                        gstHolderError = null
                    },
                    label = { Text("GST Holder Name *") },
                    placeholder = { Text("Enter GST holder name") },
                    isError = gstHolderError != null,
                    supportingText = gstHolderError?.let { err -> { Text(err, color = ErrorRed) } },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gst_holder_name_input")
                )

                OutlinedTextField(
                    value = gstinInput,
                    onValueChange = { raw ->
                        gstinInput = GstRegistrationValidator.normalizeGstin(raw)
                        gstNumberError = null
                    },
                    label = { Text("GST Number *") },
                    placeholder = { Text("e.g., 19AABCM1234F1Z5") },
                    isError = gstNumberError != null,
                    supportingText = gstNumberError?.let { err -> { Text(err, color = ErrorRed) } },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gst_number_input")
                )

                Spacer(Modifier.height(2.dp))

                // Student (Male / Female) selection box placed BELOW the GST fields
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GstCategoryOptionButton(
                        icon = Icons.Outlined.School,
                        label = "Student (Male / Female)",
                        selected = selectedCategory == GstUserCategory.STUDENT,
                        onClick = {
                            selectedCategory = GstUserCategory.STUDENT
                            gstHolderError = null
                            gstNumberError = null
                            studentNameError = null
                            enrolmentError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "gst_category_student"
                    )
                    Text(
                        text = "All Students (Male & Female)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                // Student required fields
                OutlinedTextField(
                    value = studentNameInput,
                    onValueChange = { raw ->
                        studentNameInput = GstRegistrationValidator.sanitizeHolderName(raw)
                        studentNameError = null
                    },
                    label = { Text("Student Name *") },
                    placeholder = { Text("Enter student name") },
                    isError = studentNameError != null,
                    supportingText = studentNameError?.let { err -> { Text(err, color = ErrorRed) } },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gst_student_name_input")
                )

                OutlinedTextField(
                    value = enrolmentInput,
                    onValueChange = { raw ->
                        enrolmentInput = GstRegistrationValidator.sanitizeEnrolmentId(raw)
                        enrolmentError = null
                    },
                    label = { Text("Enrolment ID *") },
                    placeholder = { Text("Enter enrolment ID") },
                    isError = enrolmentError != null,
                    supportingText = enrolmentError?.let { err -> { Text(err, color = ErrorRed) } },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gst_enrolment_id_input")
                )
            }

            // Save GST Registration button fixed at the bottom of the card / dialog
            if (fixedBottomSaveButton) {
                HorizontalDivider(color = CardBorder)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = handleSaveClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("gst_save_btn")
                ) {
                    Text(
                        text = "Save GST Registration",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun GstCategoryOptionButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MagentaLightContainer else SurfaceWhite,
        animationSpec = tween(160),
        label = "gst_cat_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) MagentaPrimary else CardBorder,
        animationSpec = tween(160),
        label = "gst_cat_border"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MagentaPrimary else TextSecondary,
        animationSpec = tween(160),
        label = "gst_cat_fg"
    )

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = MagentaPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
