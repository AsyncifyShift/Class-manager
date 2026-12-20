package com.example.auth

import android.content.Context
import com.example.R
import com.google.firebase.auth.FirebaseUser

/**
 * Single-owner authorization guard matching the Firestore Security Rules allowlist.
 * Both email equality (case-insensitive) and `email_verified == true` are enforced.
 */
object OwnerConfig {
    fun allowedOwnerEmail(context: Context): String =
        context.applicationContext.getString(R.string.allowed_owner_email).trim().lowercase()

    fun isVerifiedOwner(user: FirebaseUser?, context: Context): Boolean {
        if (user == null || !user.isEmailVerified) return false
        val allowed = allowedOwnerEmail(context)
        if (allowed.isEmpty()) return false
        return user.email?.trim()?.lowercase() == allowed
    }
}
