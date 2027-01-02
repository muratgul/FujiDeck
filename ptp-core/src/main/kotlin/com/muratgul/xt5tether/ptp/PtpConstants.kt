package com.muratgul.xt5tether.ptp

/**
 * Standard PIMA 15740 (PTP) and Fujifilm X-T5 vendor-specific constants.
 *
 * Vendor constants verified against MIT-licensed references (mikefsq/ptp, petabyt/libfuji).
 */
object PtpConstants {
    // USB IDs
    const val FUJI_VENDOR_ID = 0x04CB
    const val FUJI_XT5_PRODUCT_ID = 0x02FC

    // PTP USB Class / Subclass / Protocol (Still Image / PTP)
    const val USB_CLASS_IMAGE = 6
    const val USB_SUBCLASS_STILL_IMAGE = 1
    const val USB_PROTOCOL_PTP = 1

    // Container Types
    const val CONTAINER_COMMAND = 0x0001
    const val CONTAINER_DATA = 0x0002
    const val CONTAINER_RESPONSE = 0x0003
    const val CONTAINER_EVENT = 0x0004

    const val HEADER_SIZE = 12

    // Standard PTP Operation Codes
    const val OP_GET_DEVICE_INFO = 0x1001
    const val OP_OPEN_SESSION = 0x1002
    const val OP_CLOSE_SESSION = 0x1003
    const val OP_GET_STORAGE_IDS = 0x1004
    const val OP_GET_STORAGE_INFO = 0x1005
    const val OP_GET_NUM_OBJECTS = 0x1006
    const val OP_GET_OBJECT_HANDLES = 0x1007
    const val OP_GET_OBJECT_INFO = 0x1008
    const val OP_GET_OBJECT = 0x1009
    const val OP_DELETE_OBJECT = 0x100B
    const val OP_GET_DEVICE_PROP_DESC = 0x1014
    const val OP_GET_DEVICE_PROP_VALUE = 0x1015
    const val OP_SET_DEVICE_PROP_VALUE = 0x1016
    const val OP_TERMINATE_OPEN_CAPTURE = 0x1018
    const val OP_INITIATE_CAPTURE = 0x100E
    const val OP_INITIATE_OPEN_CAPTURE = 0x101C

    // Standard PTP Response Codes
    const val RESP_OK = 0x2001
    const val RESP_GENERAL_ERROR = 0x2002
    const val RESP_SESSION_NOT_OPEN = 0x2003
    const val RESP_INVALID_TRANSACTION_ID = 0x2004
    const val RESP_OPERATION_NOT_SUPPORTED = 0x2005
    const val RESP_PARAMETER_NOT_SUPPORTED = 0x2006
    const val RESP_INCOMPLETE_TRANSFER = 0x2007
    const val RESP_INVALID_STORAGE_ID = 0x2008
    const val RESP_INVALID_OBJECT_HANDLE = 0x2009
    const val RESP_DEVICE_PROP_NOT_SUPPORTED = 0x200A
    const val RESP_STORE_FULL = 0x200C
    const val RESP_ACCESS_DENIED = 0x200F
    const val RESP_DEVICE_BUSY = 0x2019
    const val RESP_SESSION_ALREADY_OPEN = 0x201E
    const val RESP_FUJI_INVALID_STATE = 0xA001
    const val RESP_FUJI_WRITE_REFUSED = 0xA002

    // Standard PTP Event Codes
    const val EVENT_OBJECT_ADDED = 0x4002
    const val EVENT_OBJECT_REMOVED = 0x4003
    const val EVENT_DEVICE_PROP_CHANGED = 0x4006
    const val EVENT_CAPTURE_COMPLETE = 0x400D

    // Fujifilm X-T5 Tether Stores & Objects
    const val FUJI_STILL_STORE = 0x10000001L
    const val FUJI_LIVE_STORE = 0x10000002L
    const val FUJI_LIVE_VIEW_HANDLE = 0x80000001L

    // Standard PTP Device Properties
    const val PROP_BATTERY_LEVEL = 0x5001
    const val PROP_WHITE_BALANCE = 0x5005
    const val PROP_F_NUMBER = 0x5007
    const val PROP_FOCAL_LENGTH = 0x5008
    const val PROP_EXPOSURE_TIME = 0x500D
    const val PROP_EXPOSURE_INDEX = 0x500F
    const val PROP_EXPOSURE_BIAS = 0x5010

    // Fujifilm Vendor Properties
    const val PROP_FILM_SIMULATION = 0xD001
    const val PROP_IMAGE_QUALITY = 0xD002
    const val PROP_FUJI_EXPOSURE_TIME = 0xD00F
    const val PROP_COLOR_TEMPERATURE = 0xD017
    const val PROP_FUJI_ISO = 0xD02A
    const val PROP_FUJI_EXPOSURE_BIAS = 0x5015
    const val PROP_FUJI_FACE_EYE_AF = 0xD112
    const val PROP_FUJI_FOCUS_AREA = 0xD17C
    const val PROP_FUJI_FOCUS_AREA_EXT = 0xD17E
    const val PROP_FUJI_FOCUS_POINT = 0xD347
    const val PROP_FUJI_BATTERY_INFO2 = 0xD36B
    const val PROP_PRIORITY_MODE = 0xD207
    const val PRIORITY_CAMERA = 0x0001
    const val PRIORITY_HOST = 0x0002

    const val PROP_RELEASE_GESTURE = 0xD208
    const val PROP_AF_STATUS = 0xD209
    const val PROP_MEDIA_RECORD = 0xD20C
    const val PROP_CURRENT_STATE = 0xD212
    const val PROP_FUJI_MOVIE_RECORD = 0xD220

    fun hex16(code: Int): String = "0x%04X".format(code and 0xFFFF)
    fun hex32(value: Long): String = "0x%08X".format(value and 0xFFFFFFFFL)

    fun operationName(code: Int): String = when (code and 0xFFFF) {
        OP_GET_DEVICE_INFO -> "GetDeviceInfo"
        OP_OPEN_SESSION -> "OpenSession"
        OP_CLOSE_SESSION -> "CloseSession"
        OP_GET_STORAGE_IDS -> "GetStorageIDs"
        OP_GET_STORAGE_INFO -> "GetStorageInfo"
        OP_GET_NUM_OBJECTS -> "GetNumObjects"
        OP_GET_OBJECT_HANDLES -> "GetObjectHandles"
        OP_GET_OBJECT_INFO -> "GetObjectInfo"
        OP_GET_OBJECT -> "GetObject"
        OP_DELETE_OBJECT -> "DeleteObject"
        OP_INITIATE_CAPTURE -> "InitiateCapture"
        OP_GET_DEVICE_PROP_DESC -> "GetDevicePropDesc"
        OP_GET_DEVICE_PROP_VALUE -> "GetDevicePropValue"
        OP_SET_DEVICE_PROP_VALUE -> "SetDevicePropValue"
        OP_TERMINATE_OPEN_CAPTURE -> "TerminateOpenCapture"
        OP_INITIATE_OPEN_CAPTURE -> "InitiateOpenCapture"
        else -> "UnknownOp"
    }

    fun responseName(code: Int): String = when (code and 0xFFFF) {
        RESP_OK -> "OK"
        RESP_GENERAL_ERROR -> "GeneralError"
        RESP_SESSION_NOT_OPEN -> "SessionNotOpen"
        RESP_INVALID_TRANSACTION_ID -> "InvalidTransactionID"
        RESP_OPERATION_NOT_SUPPORTED -> "OperationNotSupported"
        RESP_PARAMETER_NOT_SUPPORTED -> "ParameterNotSupported"
        RESP_INCOMPLETE_TRANSFER -> "IncompleteTransfer"
        RESP_INVALID_STORAGE_ID -> "InvalidStorageID"
        RESP_INVALID_OBJECT_HANDLE -> "InvalidObjectHandle"
        RESP_DEVICE_PROP_NOT_SUPPORTED -> "DevicePropNotSupported"
        RESP_STORE_FULL -> "StoreFull"
        RESP_ACCESS_DENIED -> "AccessDenied"
        RESP_DEVICE_BUSY -> "DeviceBusy"
        RESP_SESSION_ALREADY_OPEN -> "SessionAlreadyOpen"
        RESP_FUJI_INVALID_STATE -> "FujiInvalidState"
        RESP_FUJI_WRITE_REFUSED -> "FujiWriteRefused"
        else -> "UnknownResponse"
    }

    fun eventName(code: Int): String = when (code and 0xFFFF) {
        EVENT_OBJECT_ADDED -> "ObjectAdded"
        EVENT_OBJECT_REMOVED -> "ObjectRemoved"
        EVENT_DEVICE_PROP_CHANGED -> "DevicePropChanged"
        EVENT_CAPTURE_COMPLETE -> "CaptureComplete"
        else -> "VendorEvent"
    }

    fun propertyName(code: Int): String = when (code and 0xFFFF) {
        PROP_BATTERY_LEVEL -> "BatteryLevel"
        PROP_WHITE_BALANCE -> "WhiteBalance"
        PROP_F_NUMBER -> "FNumber"
        PROP_FOCAL_LENGTH -> "FocalLength"
        PROP_EXPOSURE_TIME -> "ExposureTime"
        PROP_EXPOSURE_INDEX -> "ExposureIndex(ISO)"
        PROP_EXPOSURE_BIAS -> "ExposureBiasCompensation"
        PROP_FUJI_EXPOSURE_BIAS -> "FujiExposureBias"
        PROP_FILM_SIMULATION -> "FilmSimulation"
        PROP_IMAGE_QUALITY -> "ImageQuality"
        PROP_FUJI_EXPOSURE_TIME -> "FujiExposureTime"
        PROP_COLOR_TEMPERATURE -> "ColorTemperature(Kelvin)"
        PROP_FUJI_ISO -> "FujiISO"
        PROP_FUJI_FACE_EYE_AF -> "FaceEyeAF"
        PROP_FUJI_FOCUS_AREA -> "FocusArea"
        PROP_FUJI_FOCUS_AREA_EXT -> "FocusAreaExt"
        PROP_FUJI_FOCUS_POINT -> "FocusPoint"
        PROP_FUJI_BATTERY_INFO2 -> "BatteryInfo2"
        PROP_PRIORITY_MODE -> "PriorityMode"
        PROP_RELEASE_GESTURE -> "ReleaseGesture"
        PROP_AF_STATUS -> "AFStatus"
        PROP_MEDIA_RECORD -> "MediaRecord"
        PROP_CURRENT_STATE -> "CurrentState/GetBufferCapacity3"
        PROP_FUJI_MOVIE_RECORD -> "MovieRecord"
        else -> "Prop"
    }
}
