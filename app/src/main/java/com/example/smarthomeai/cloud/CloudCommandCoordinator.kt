package com.example.smarthomeai.cloud

import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

sealed class CloudCommandOutcome {
    data class Accepted(val ack: CloudCommandAck) : CloudCommandOutcome()
    data class Rejected(val ack: CloudCommandAck, val message: String) : CloudCommandOutcome()
    data class Failed(val ack: CloudCommandAck, val message: String) : CloudCommandOutcome()
    data class Expired(val ack: CloudCommandAck, val message: String) : CloudCommandOutcome()
    data class Timeout(val message: String) : CloudCommandOutcome()
    data class Error(val error: CloudError, val message: String) : CloudCommandOutcome()
}

/**
 * Pure Kotlin coordinator that dispatches a Cloud command to RTDB and awaits its ACK with timeout.
 * Must not import any Firebase SDK types.
 */
class CloudCommandCoordinator(
    private val deviceRepository: CloudDeviceRepository,
    private val idGenerator: () -> String = {
        "cmd_${UUID.randomUUID().toString().replace("-", "").take(20)}"
    },
    private val timeoutMs: Long = DEFAULT_ACK_TIMEOUT_MS
) {
    suspend fun execute(
        uid: String,
        homeId: String,
        deviceId: String,
        type: CloudCommandType,
        params: Map<String, Any>,
        ttlMs: Long = CloudMapper.DEFAULT_COMMAND_TTL_MS
    ): CloudCommandOutcome {
        val cmdId = idGenerator()
        if (!RtdbPaths.isValidEntityId(cmdId)) {
            return CloudCommandOutcome.Error(
                CloudError.InvalidData,
                "Mã lệnh Cloud không hợp lệ."
            )
        }

        val payload = try {
            CloudMapper.buildCommandPayload(
                type = type,
                params = params,
                createdByUid = uid,
                timestampValue = CloudMapper.SERVER_TIMESTAMP_PLACEHOLDER,
                ttlMs = ttlMs
            )
        } catch (e: IllegalArgumentException) {
            return CloudCommandOutcome.Error(
                CloudError.InvalidData,
                e.message ?: "Tham số lệnh Cloud không hợp lệ."
            )
        }

        when (val sendResult = deviceRepository.sendCommand(uid, homeId, deviceId, cmdId, payload)) {
            is CloudResult.Ok -> Unit
            is CloudResult.Err -> {
                return CloudCommandOutcome.Error(
                    sendResult.error,
                    friendlyCloudErrorMessage(sendResult.error, sendResult.message)
                )
            }
            CloudResult.Unavailable -> {
                return CloudCommandOutcome.Error(
                    CloudError.Offline,
                    "Dịch vụ Cloud hiện không khả dụng."
                )
            }
        }

        val ackResult = withTimeoutOrNull(timeoutMs) {
            deviceRepository.observeAck(uid, homeId, deviceId, cmdId)
                .mapNotNull { result ->
                    when (result) {
                        is CloudResult.Ok -> result.data?.let { CloudResult.Ok(it) }
                        is CloudResult.Err -> result
                        CloudResult.Unavailable -> CloudResult.Unavailable
                    }
                }
                .firstOrNull()
        }

        return when (ackResult) {
            null -> CloudCommandOutcome.Timeout(DEFAULT_TIMEOUT_MESSAGE)
            is CloudResult.Ok -> when (ackResult.data.result) {
                CloudAckResult.OK -> CloudCommandOutcome.Accepted(ackResult.data)
                CloudAckResult.REJECTED -> CloudCommandOutcome.Rejected(
                    ackResult.data,
                    DEFAULT_REJECTED_MESSAGE
                )
                CloudAckResult.EXPIRED -> CloudCommandOutcome.Expired(
                    ackResult.data,
                    DEFAULT_EXPIRED_MESSAGE
                )
                CloudAckResult.FAILED -> CloudCommandOutcome.Failed(
                    ackResult.data,
                    DEFAULT_FAILED_MESSAGE
                )
            }
            is CloudResult.Err -> CloudCommandOutcome.Error(
                ackResult.error,
                friendlyCloudErrorMessage(ackResult.error, ackResult.message)
            )
            CloudResult.Unavailable -> CloudCommandOutcome.Error(
                CloudError.Offline,
                "Dịch vụ Cloud hiện không khả dụng."
            )
        }
    }

    companion object {
        const val DEFAULT_ACK_TIMEOUT_MS: Long = 15_000L
        const val DEFAULT_ACCEPTED_MESSAGE: String = "ESP32 đã xác nhận qua Cloud"
        const val DEFAULT_REJECTED_MESSAGE: String =
            "ESP32 từ chối lệnh (kiểm tra chế độ bảo vệ / vật cản / mưa / khói)."
        const val DEFAULT_EXPIRED_MESSAGE: String =
            "Lệnh Cloud đã hết hạn trước khi ESP32 nhận được."
        const val DEFAULT_FAILED_MESSAGE: String =
            "ESP32 không thực thi được lệnh qua Cloud."
        const val DEFAULT_TIMEOUT_MESSAGE: String =
            "ESP32 không phản hồi qua Cloud. Kiểm tra Wi-Fi thiết bị."

        internal fun friendlyCloudErrorMessage(error: CloudError, detail: String?): String = when (error) {
            CloudError.Offline -> "Không có kết nối mạng để gửi lệnh Cloud."
            CloudError.Timeout -> "Kết nối Cloud quá hạn khi gửi lệnh."
            CloudError.PermissionDenied -> "Không có quyền gửi lệnh tới thiết bị Cloud này."
            CloudError.Unauthenticated -> "Phiên đăng nhập Cloud đã hết hạn. Vui lòng đăng nhập lại."
            CloudError.InvalidData -> detail?.takeIf { it.isNotBlank() } ?: "Dữ liệu lệnh Cloud không hợp lệ."
            CloudError.NotFound -> "Không tìm thấy thiết bị Cloud."
            CloudError.Conflict -> "Xung đột mã lệnh Cloud. Vui lòng thử lại."
            CloudError.Unknown -> detail?.takeIf { it.isNotBlank() } ?: "Lỗi gửi lệnh Cloud."
        }
    }
}
