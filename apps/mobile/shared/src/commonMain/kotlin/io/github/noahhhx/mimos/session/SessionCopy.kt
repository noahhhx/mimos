package io.github.noahhhx.mimos.session

fun SignedOutNotice.message(): String =
    when (this) {
        SignedOutNotice.Expired -> "Your session ended. Sign in again."
        SignedOutNotice.Unreadable ->
            "Could not read your saved sign-in. Sign in again."
        is SignedOutNotice.SignInFailed -> "Sign in did not finish. $reason"
    }
