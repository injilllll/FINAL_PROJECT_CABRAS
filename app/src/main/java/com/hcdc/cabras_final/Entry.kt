package com.hcdc.cabras_final

import com.google.firebase.database.IgnoreExtraProperties

@IgnoreExtraProperties
data class Entry(
    var field1: String = "",
    var field2: String = ""
) {
    // Default no-argument constructor required by Firebase
    constructor() : this("", "")
}
