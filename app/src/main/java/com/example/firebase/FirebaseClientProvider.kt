package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Resolves Firebase services bound strictly to the provisioned named Firestore database
 * (`R.string.firestore_database_id`) rather than the default database.
 */
object FirebaseClientProvider {
    @Volatile
    private var cachedFirestore: FirebaseFirestore? = null

    fun auth(): FirebaseAuth = Firebase.auth

    fun firestore(context: Context): FirebaseFirestore {
        cachedFirestore?.let { return it }
        return synchronized(this) {
            cachedFirestore ?: run {
                val appContext = context.applicationContext
                val databaseId = appContext.getString(R.string.firestore_database_id)
                FirebaseFirestore.getInstance(databaseId).also { cachedFirestore = it }
            }
        }
    }

    fun databaseId(context: Context): String {
        return context.applicationContext.getString(R.string.firestore_database_id)
    }
}
