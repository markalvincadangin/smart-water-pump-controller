#pragma once

#include <stddef.h>
#include <stdint.h>

// Shared SmartFlow RS-485 wire-protocol contract (master_node <-> sensor_node)
#define SMARTFLOW_RS485_BAUD              115200UL
#define SMARTFLOW_RS485_RX_LINE_MAX       160
#define SMARTFLOW_RS485_FRAME_TIMEOUT_MS  350
#define SMARTFLOW_RS485_MAX_RETRIES       3
#define SMARTFLOW_RS485_RX_TO_TX_GUARD_US 1200

#ifdef __cplusplus
extern "C" {
#endif

uint16_t smartflow_crc16_modbus(const uint8_t* data, size_t len);

#ifdef __cplusplus
}
#endif
