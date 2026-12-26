package dev.flowtype.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API

class FlowTypeIssueRegistry : IssueRegistry() {
    override val issues = listOf(TypedTextLogDetector.ISSUE)
    override val api = CURRENT_API
    override val minApi = 12
    override val vendor = Vendor(vendorName = "FlowType", identifier = "flowtype")
}
