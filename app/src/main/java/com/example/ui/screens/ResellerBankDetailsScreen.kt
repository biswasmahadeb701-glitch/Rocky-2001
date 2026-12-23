package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ResellerBankDetailsEntity
import com.example.data.repository.ResellerBankFieldErrors
import com.example.data.repository.ResellerBankFormInput
import com.example.data.repository.ResellerBankValidationResult
import com.example.data.repository.ResellerBankValidator
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResellerBankDetailsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val savedDetails by viewModel.resellerBankDetails.collectAsStateWithLifecycle()
    var isEditing by remember { mutableStateOf(savedDetails == null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(savedDetails?.id) {
        if (savedDetails == null) {
            isEditing = true
        }
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("reseller_bank_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            "Bank Details & Payment",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Reseller payout account",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 600.dp)
                .navigationBarsPadding()
        ) {
            // Security & Payout Hero Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(MagentaPrimary, Color(0xFF6B1E6E))
                        )
                    )
                    .padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.18f),
                        shape = CircleShape,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Encrypted Reseller Payout Setup",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Your bank account number & UPI ID are encrypted securely in the database. Only the last 4 digits are ever shown.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = Pair(isEditing, savedDetails),
                label = "reseller_bank_mode"
            ) { (editing, details) ->
                if (!editing && details != null) {
                    ResellerBankDetailsCard(
                        details = details,
                        onEditClick = { isEditing = true },
                        showActionButton = true
                    )
                } else {
                    ResellerBankDetailsForm(
                        existingDetails = details,
                        isSaving = isSaving,
                        onCancel = if (details != null) ({ isEditing = false }) else null,
                        onSubmit = { input ->
                            isSaving = true
                            viewModel.saveResellerBankDetails(
                                accountHolderName = input.accountHolderName,
                                ifscCode = input.ifscCode,
                                accountNumber = input.accountNumber,
                                confirmAccountNumber = input.confirmAccountNumber,
                                upiId = input.upiId
                            ) { result ->
                                isSaving = false
                                if (result.isSuccess) {
                                    isEditing = false
                                }
                            }
                        }
                    )
                }
            }

            // Helpful Payout Info Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Privacy & Payout Guidelines",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "• Ensure the Bank Account Holder Name matches your bank passbook or KYC record.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        "• IFSC Code must be 11 characters (4 letters, '0', then 6 alphanumeric characters).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        "• For your security, full account numbers are never shown publicly—re-enter the account number whenever updating details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun ResellerBankDetailsCard(
    details: ResellerBankDetailsEntity?,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
    showActionButton: Boolean = true
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(
            1.dp,
            if (details != null) SuccessGreen.copy(alpha = 0.35f) else CardBorder
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("reseller_bank_profile_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = if (details != null) SuccessGreen.copy(alpha = 0.14f) else MagentaLightContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (details != null) Icons.Outlined.AccountBalance else Icons.Outlined.AccountBalanceWallet,
                                contentDescription = null,
                                tint = if (details != null) SuccessGreen else MagentaPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            "Bank & Payment Details",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (details != null) "Encrypted • Ready for reseller payouts" else "Add details to receive reseller payouts",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (details != null) SuccessGreen else TextSecondary
                        )
                    }
                }
                if (details != null) {
                    Surface(
                        color = SuccessGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "Saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = SuccessGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (details == null) {
                Text(
                    "Save your Bank Account Holder Name, IFSC Code, Account Number, and UPI ID to receive payments directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (showActionButton) {
                    Button(
                        onClick = onEditClick,
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("add_reseller_bank_btn")
                    ) {
                        Icon(
                            Icons.Outlined.AddCard,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Add Bank Details", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                HorizontalDivider(color = CardBorder)
                MaskedDetailRow(
                    icon = Icons.Outlined.Person,
                    label = "Account Holder",
                    value = details.accountHolderName
                )
                MaskedDetailRow(
                    icon = Icons.Outlined.AccountBalance,
                    label = "IFSC Code",
                    value = details.ifscCode
                )
                MaskedDetailRow(
                    icon = Icons.Outlined.Pin,
                    label = "Account Number",
                    value = ResellerBankValidator.maskAccountNumber(details.accountNumberLast4),
                    valueTestTag = "masked_bank_account_text"
                )
                MaskedDetailRow(
                    icon = Icons.Outlined.QrCode2,
                    label = "UPI ID",
                    value = details.upiIdDisplay
                )
                val updatedLabel = remember(details.updatedAtMillis) {
                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                        .format(Date(details.updatedAtMillis))
                }
                Text(
                    "Last updated: $updatedLabel • Only last 4 digits shown",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                if (showActionButton) {
                    OutlinedButton(
                        onClick = onEditClick,
                        border = BorderStroke(1.dp, MagentaPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("edit_reseller_bank_btn")
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = MagentaPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Edit Bank Details", color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaskedDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueTestTag: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.width(110.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .then(if (valueTestTag != null) Modifier.testTag(valueTestTag) else Modifier)
        )
    }
}

@Composable
private fun ResellerBankDetailsForm(
    existingDetails: ResellerBankDetailsEntity?,
    isSaving: Boolean,
    onCancel: (() -> Unit)?,
    onSubmit: (ResellerBankFormInput) -> Unit
) {
    var holderName by remember(existingDetails?.id) {
        mutableStateOf(existingDetails?.accountHolderName.orEmpty())
    }
    var ifscCode by remember(existingDetails?.id) {
        mutableStateOf(existingDetails?.ifscCode.orEmpty())
    }
    var accountNumber by remember(existingDetails?.id) { mutableStateOf("") }
    var confirmAccountNumber by remember(existingDetails?.id) { mutableStateOf("") }
    var upiId by remember(existingDetails?.id) {
        mutableStateOf(existingDetails?.upiIdDisplay.orEmpty())
    }
    var showAccountDigits by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf(ResellerBankFieldErrors()) }

    val accountsMatch = confirmAccountNumber.isNotEmpty() &&
        accountNumber.isNotEmpty() &&
        confirmAccountNumber == accountNumber

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (existingDetails == null) "Enter Bank & Payment Information" else "Update Bank & Payment Information",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (existingDetails != null) {
                Surface(
                    color = MagentaLightContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Current saved account: ${ResellerBankValidator.maskAccountNumber(existingDetails.accountNumberLast4)}. Re-enter the full account number to confirm changes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MagentaPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // 1. Bank Account Holder Name
            OutlinedTextField(
                value = holderName,
                onValueChange = { raw ->
                    holderName = ResellerBankValidator.sanitizeHolderName(raw)
                    errors = errors.copy(accountHolderNameError = null)
                },
                label = { Text("1. Bank Account Holder Name *") },
                placeholder = { Text("e.g., Mahadeb Biswas") },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                isError = errors.accountHolderNameError != null,
                supportingText = {
                    errors.accountHolderNameError?.let { Text(it, color = ErrorRed) }
                        ?: Text("Full name as printed on your bank account")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bank_holder_name_input")
            )

            // 2. IFSC Code
            OutlinedTextField(
                value = ifscCode,
                onValueChange = { raw ->
                    ifscCode = ResellerBankValidator.normalizeIfsc(raw)
                    errors = errors.copy(ifscCodeError = null)
                },
                label = { Text("2. IFSC Code *") },
                placeholder = { Text("e.g., SBIN0001234") },
                leadingIcon = { Icon(Icons.Outlined.AccountBalance, contentDescription = null) },
                isError = errors.ifscCodeError != null,
                supportingText = {
                    errors.ifscCodeError?.let { Text(it, color = ErrorRed) }
                        ?: Text("${ifscCode.length}/11 characters • 4 letters + 0 + 6 letters/digits")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bank_ifsc_input")
            )

            // 3. Bank Account Number
            OutlinedTextField(
                value = accountNumber,
                onValueChange = { raw ->
                    accountNumber = ResellerBankValidator.filterAccountDigits(raw)
                    errors = errors.copy(accountNumberError = null, confirmAccountNumberError = null)
                },
                label = { Text("3. Bank Account Number *") },
                placeholder = { Text("Enter 9 to 18 digit account number") },
                leadingIcon = { Icon(Icons.Outlined.Pin, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showAccountDigits = !showAccountDigits }) {
                        Icon(
                            imageVector = if (showAccountDigits) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showAccountDigits) "Hide account number" else "Show account number"
                        )
                    }
                },
                visualTransformation = if (showAccountDigits) VisualTransformation.None else PasswordVisualTransformation(),
                isError = errors.accountNumberError != null,
                supportingText = {
                    errors.accountNumberError?.let { Text(it, color = ErrorRed) }
                        ?: Text("${accountNumber.length} digits entered • Masked for privacy")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bank_account_number_input")
            )

            // 4. Confirm Bank Account Number
            OutlinedTextField(
                value = confirmAccountNumber,
                onValueChange = { raw ->
                    confirmAccountNumber = ResellerBankValidator.filterAccountDigits(raw)
                    errors = errors.copy(confirmAccountNumberError = null)
                },
                label = { Text("4. Confirm Bank Account Number *") },
                placeholder = { Text("Re-enter account number") },
                leadingIcon = { Icon(Icons.Outlined.VerifiedUser, contentDescription = null) },
                trailingIcon = {
                    if (accountsMatch) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Account numbers match",
                            tint = SuccessGreen
                        )
                    }
                },
                isError = errors.confirmAccountNumberError != null ||
                    (confirmAccountNumber.isNotEmpty() && confirmAccountNumber != accountNumber),
                supportingText = {
                    when {
                        errors.confirmAccountNumberError != null ->
                            Text(errors.confirmAccountNumberError!!, color = ErrorRed)
                        confirmAccountNumber.isNotEmpty() && confirmAccountNumber != accountNumber ->
                            Text("Account numbers do not match.", color = ErrorRed)
                        accountsMatch ->
                            Text("Account numbers match", color = SuccessGreen)
                        else -> Text("Must exactly match Bank Account Number above")
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bank_confirm_account_input")
            )

            // 5. UPI ID
            OutlinedTextField(
                value = upiId,
                onValueChange = { raw ->
                    upiId = ResellerBankValidator.sanitizeUpiId(raw)
                    errors = errors.copy(upiIdError = null)
                },
                label = { Text("5. UPI ID *") },
                placeholder = { Text("e.g., yourname@okaxis") },
                leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null) },
                isError = errors.upiIdError != null,
                supportingText = {
                    errors.upiIdError?.let { Text(it, color = ErrorRed) }
                        ?: Text("Required for instant reseller payout transfers")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bank_upi_id_input")
            )

            AnimatedVisibility(visible = errors.hasErrors) {
                Surface(
                    color = ErrorRed.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        errors.firstErrorMessage() ?: "Please fill in all required fields correctly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                enabled = !isSaving,
                onClick = {
                    val input = ResellerBankFormInput(
                        accountHolderName = holderName,
                        ifscCode = ifscCode,
                        accountNumber = accountNumber,
                        confirmAccountNumber = confirmAccountNumber,
                        upiId = upiId
                    )
                    when (val validation = ResellerBankValidator.validateAll(input)) {
                        is ResellerBankValidationResult.Invalid -> {
                            errors = validation.errors
                        }
                        is ResellerBankValidationResult.Valid -> {
                            errors = ResellerBankFieldErrors()
                            onSubmit(input)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("save_bank_details_btn")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Saving...", color = Color.White, fontWeight = FontWeight.Bold)
                } else {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Save Bank Details", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            if (onCancel != null) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("cancel_bank_edit_btn")
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        }
    }
}
