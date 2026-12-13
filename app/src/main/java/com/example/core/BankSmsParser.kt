package com.example.core

import kotlin.math.abs

/**
 * Pure-Kotlin bank SMS & notification parser (zero android.* dependencies for KMP portability).
 * Extracts transaction amounts, merchant names, card/account digits, bank names, categories,
 * and upcoming debt/bill due-date alerts from incoming financial messages.
 */
object BankSmsParser {

    private val otpNoiseRegex = Regex(
        """\b(otp|one[- ]time\s+password|verification\s+code|security\s+code|login\s+code|cvv)\b""",
        RegexOption.IGNORE_CASE
    )

    private val transactionSignalRegex = Regex(
        """\b(debited|spent|charged|paid|purchase|withdrawn|credited|deposited|received|refund|transferred|sent|payment|txn|transaction|upi|pos|statement|due|emi|autopay|renewal)\b""",
        RegexOption.IGNORE_CASE
    )

    private val amountRegex = Regex(
        """(?:USD|US\$|\$|INR|RS\.?|₹|EUR|€|GBP|£)\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val fallbackAmountRegex = Regex(
        """\b(?:amt|amount|of|for)\s+([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val accountLast4Regex = Regex(
        """(?:ending\s*(?:in|with)?|card|acct|account|a/c|xx|\*{2,4})\s*[:#\-]?\s*([0-9]{4})\b""",
        RegexOption.IGNORE_CASE
    )

    private val merchantRegex = Regex(
        """\b(?:at|to|towards|merchant|from)\s+([A-Za-z0-9&'.,\- ]{2,45}?)(?=\s+(?:on|using|via|with|for|ref|avl|bal|card|ending|if|not|due)\b|[.!?\n]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val dueNoticeRegex = Regex(
        """\b(due\s*(?:on|by|in)|statement\s+balance|minimum\s+due|upcoming\s+(?:payment|renewal|autopay)|emi\s+due|bill\s+due)\b""",
        RegexOption.IGNORE_CASE
    )

    private val dueInDaysRegex = Regex(
        """\bin\s+([0-9]{1,2})\s+days?\b""",
        RegexOption.IGNORE_CASE
    )

    private val knownBanks = listOf(
        "Chase", "Bank of America", "BofA", "Citi", "Citibank", "Wells Fargo", "Capital One",
        "Amex", "American Express", "Discover", "HSBC", "Barclays", "Revolut", "Wise",
        "HDFC", "ICICI", "SBI", "Axis Bank", "Kotak", "PayPal", "Venmo", "Cash App",
        "Apple Card", "Monzo", "Chime", "SoFi"
    )

    fun parse(
        sender: String,
        body: String,
        userId: String,
        source: TransactionSource = TransactionSource.SMS,
        nowMillis: Long
    ): ParsedBankMessage {
        val cleanBody = body.trim().replace(Regex("""\s+"""), " ")
        if (cleanBody.isBlank()) {
            return ParsedBankMessage(null, null, 0f, "Empty message")
        }

        if (otpNoiseRegex.containsMatchIn(cleanBody) && !cleanBody.contains("spent", ignoreCase = true) &&
            !cleanBody.contains("debited", ignoreCase = true) && !cleanBody.contains("charged", ignoreCase = true)
        ) {
            return ParsedBankMessage(null, null, 0f, "Ignored OTP/verification message")
        }

        if (!transactionSignalRegex.containsMatchIn(cleanBody)) {
            return ParsedBankMessage(null, null, 0f, "No financial transaction signal detected")
        }

        val amount = extractAmount(cleanBody)
            ?: return ParsedBankMessage(null, null, 0.1f, "No monetary amount found")

        if (amount <= 0.0) {
            return ParsedBankMessage(null, null, 0.1f, "Non-positive amount ignored")
        }

        val bankName = detectBankName(sender, cleanBody)
        val last4 = accountLast4Regex.find(cleanBody)?.groupValues?.getOrNull(1).orEmpty()
        val idSuffix = abs((sender + cleanBody + nowMillis).hashCode()).toString(36)

        // Check if this message is an upcoming debt/bill due notice rather than a settled charge
        if (dueNoticeRegex.containsMatchIn(cleanBody) &&
            !cleanBody.contains("debited", ignoreCase = true) &&
            !cleanBody.contains("spent", ignoreCase = true) &&
            !cleanBody.contains("charged", ignoreCase = true)
        ) {
            val daysOffset = dueInDaysRegex.find(cleanBody)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 3
            val dueMillis = nowMillis + daysOffset * 86_400_000L
            val isDebt = cleanBody.contains("loan", ignoreCase = true) ||
                cleanBody.contains("emi", ignoreCase = true) ||
                cleanBody.contains("card", ignoreCase = true) ||
                cleanBody.contains("statement", ignoreCase = true) ||
                cleanBody.contains("credit", ignoreCase = true)

            val title = extractMerchantOrLabel(cleanBody, bankName, if (isDebt) "Card / Loan Payment" else "Recurring Bill")
            val reminder = PaymentReminder(
                id = "rem_$idSuffix",
                userId = userId,
                title = title,
                kind = if (isDebt) ReminderKind.DEBT else ReminderKind.RECURRING,
                amount = amount,
                category = if (isDebt) "Debt" else classifyCategory(title, cleanBody, TransactionType.EXPENSE),
                counterparty = bankName.ifBlank { title },
                dueDayMillis = dueMillis,
                cadence = ReminderCadence.MONTHLY,
                paid = false
            )
            return ParsedBankMessage(
                transaction = null,
                detectedReminder = reminder,
                confidence = 0.88f,
                reason = "Detected upcoming ${reminder.kind.name.lowercase()} due notice"
            )
        }

        val txType = detectTransactionType(cleanBody)
        val title = extractMerchantOrLabel(
            cleanBody,
            bankName,
            when (txType) {
                TransactionType.INCOME -> "Bank Credit"
                TransactionType.TRANSFER -> "Account Transfer"
                TransactionType.EXPENSE -> "Card Purchase"
            }
        )
        val category = classifyCategory(title, cleanBody, txType)

        val transaction = LedgerTransaction(
            id = "tx_$idSuffix",
            userId = userId,
            title = title.take(120),
            amount = amount,
            type = txType,
            category = category,
            source = source,
            bankName = bankName.take(60),
            accountLast4 = last4.take(10),
            rawMessage = cleanBody.take(1000),
            occurredAtMillis = nowMillis
        )

        return ParsedBankMessage(
            transaction = transaction,
            detectedReminder = null,
            confidence = 0.92f,
            reason = "Parsed ${txType.name.lowercase()} of $amount at $title"
        )
    }

    private fun extractAmount(text: String): Double? {
        val raw = amountRegex.find(text)?.groupValues?.getOrNull(1)
            ?: fallbackAmountRegex.find(text)?.groupValues?.getOrNull(1)
            ?: return null
        return raw.replace(",", "").toDoubleOrNull()
    }

    private fun detectTransactionType(text: String): TransactionType {
        val lower = text.lowercase()
        return when {
            lower.contains("credited") || lower.contains("deposited") ||
                lower.contains("received") || lower.contains("refund") ||
                lower.contains("cashback") || lower.contains("salary") ||
                lower.contains("payroll") -> TransactionType.INCOME

            lower.contains("transferred") || lower.contains("transfer to") ||
                lower.contains("neft") || lower.contains("imps") ||
                lower.contains("zelle") -> TransactionType.TRANSFER

            else -> TransactionType.EXPENSE
        }
    }

    private fun detectBankName(sender: String, body: String): String {
        val combined = "$sender $body"
        knownBanks.firstOrNull { bank ->
            combined.contains(bank, ignoreCase = true)
        }?.let { return normalizeBankName(it) }

        val cleanSender = sender.replace(Regex("""^[A-Z]{2}-"""), "").trim()
        if (cleanSender.isNotBlank() && cleanSender.any { it.isLetter() }) {
            return cleanSender.take(24)
        }
        return "Bank Alert"
    }

    private fun normalizeBankName(match: String): String = when (match.lowercase()) {
        "bofa" -> "Bank of America"
        "amex" -> "American Express"
        "citi" -> "Citibank"
        else -> match
    }

    private fun extractMerchantOrLabel(body: String, bankName: String, fallback: String): String {
        val candidate = merchantRegex.find(body)?.groupValues?.getOrNull(1)?.trim()
            ?.replace(Regex("""\s+"""), " ")
            ?.trimEnd(',', '.', '-', ':')
        if (!candidate.isNullOrBlank() && candidate.length >= 2) {
            return candidate.split(" ").joinToString(" ") { word ->
                if (word.length <= 3 && word.all { it.isUpperCase() }) word
                else word.lowercase().replaceFirstChar { c -> c.uppercase() }
            }
        }
        return if (bankName.isNotBlank()) "$bankName $fallback" else fallback
    }

    fun classifyCategory(title: String, body: String, type: TransactionType): String {
        if (type == TransactionType.INCOME) return "Salary"
        val haystack = "$title $body".lowercase()
        return when {
            listOf("whole foods", "trader joe", "starbucks", "chipotle", "mcdonald", "cafe", "coffee", "restaurant", "dining", "uber eats", "doordash", "swiggy", "zomato", "bakery", "grocery", "groceries")
                .any { it in haystack } -> "Food"

            listOf("uber", "lyft", "shell", "chevron", "exxon", "metro", "transit", "airline", "flight", "parking", "fuel", "petrol", "ola")
                .any { it in haystack } -> "Transport"

            listOf("amazon", "target", "walmart", "apple store", "best buy", "ikea", "nike", "zara", "flipkart", "mall", "shop")
                .any { it in haystack } -> "Shopping"

            listOf("netflix", "spotify", "hulu", "disney", "cinema", "amc", "steam", "playstation", "youtube", "prime video")
                .any { it in haystack } -> "Entertainment"

            listOf("cvs", "walgreens", "pharmacy", "hospital", "clinic", "dental", "medical", "gym", "equinox", "fitness")
                .any { it in haystack } -> "Health"

            listOf("loan", "emi", "mortgage", "credit card payment", "card bill", "klarna", "affirm", "debt")
                .any { it in haystack } -> "Debt"

            listOf("electric", "water", "internet", "comcast", "verizon", "at&t", "t-mobile", "utility", "insurance", "rent", "bill", "autopay")
                .any { it in haystack } -> "Bills"

            else -> "Other"
        }
    }
}
