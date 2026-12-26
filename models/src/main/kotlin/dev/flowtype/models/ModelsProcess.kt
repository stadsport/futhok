package dev.flowtype.models

import android.app.Application

/**
 * The process that downloads models, the only one that may use the network. The app's manifest
 * denies the others the INTERNET permission; [require] makes a mistake fail early and clearly.
 */
internal object ModelsProcess {
    const val SUFFIX = ":models"

    fun isModels(processName: String): Boolean = processName.endsWith(SUFFIX)

    /** Call before any network use. */
    fun require(processName: String = Application.getProcessName()) {
        check(isModels(processName)) { "Network code may only run in the $SUFFIX process" }
    }
}
