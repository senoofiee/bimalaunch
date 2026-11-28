package com.ren42377.bimalaunch.data.model

/**
 * Represents a user-configured school exam portal.
 */
data class SchoolPortal(
    val id: String,
    val name: String,
    val url: String,
    val customUserAgent: String = "",
    val examKey: String = "",
    val customAppSignature: String = ""
)
