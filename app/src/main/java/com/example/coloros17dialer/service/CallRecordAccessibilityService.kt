package com.example.coloros17dialer.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Dịch vụ trợ năng rỗng. Android chỉ cho ứng dụng thu mic trong cuộc gọi khi ứng dụng đó có dịch vụ
 * trợ năng đang bật, nên lớp này chỉ cần tồn tại. Không nhận sự kiện, không đọc màn hình.
 */
class CallRecordAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit
}
