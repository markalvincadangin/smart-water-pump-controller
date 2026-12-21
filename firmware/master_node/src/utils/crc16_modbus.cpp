/**
 * @file crc16_modbus.cpp
 * @brief CRC-16 Modbus calculation utility implementation.
 */
#include "crc16_modbus.h"
#include <smartflow_protocol.h>

uint16_t Crc16::calculateModbus(const uint8_t* data, size_t len) {
  return smartflow_crc16_modbus(data, len);
}
