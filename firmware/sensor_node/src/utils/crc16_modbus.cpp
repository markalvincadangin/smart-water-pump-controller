#include "crc16_modbus.h"
#include <smartflow_protocol.h>

uint16_t crc16_modbus(const uint8_t* data, size_t len) {
  return smartflow_crc16_modbus(data, len);
}

