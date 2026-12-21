#include <unity.h>
#include <smartflow_protocol.h>

static int map_distance_to_level_pct(float dist_cm, float empty_cm, float full_cm) {
  if (empty_cm <= full_cm) return 0;
  float pct = 100.0f * (empty_cm - dist_cm) / (empty_cm - full_cm);
  if (pct < 0.0f) pct = 0.0f;
  if (pct > 100.0f) pct = 100.0f;
  return (int)(pct + 0.5f);
}

void test_shared_crc16_modbus_vector(void) {
  const uint8_t payload[] = "123456789";
  TEST_ASSERT_EQUAL_HEX16(0x4B37, smartflow_crc16_modbus(payload, 9));
}

void test_shared_rs485_constants(void) {
  TEST_ASSERT_EQUAL_UINT32(115200UL, SMARTFLOW_RS485_BAUD);
  TEST_ASSERT_EQUAL_INT(160, SMARTFLOW_RS485_RX_LINE_MAX);
  TEST_ASSERT_EQUAL_INT(350, SMARTFLOW_RS485_FRAME_TIMEOUT_MS);
}

void test_tank_level_mapping_clamps_bounds(void) {
  TEST_ASSERT_EQUAL_INT(0, map_distance_to_level_pct(120.0f, 120.0f, 30.0f));
  TEST_ASSERT_EQUAL_INT(100, map_distance_to_level_pct(30.0f, 120.0f, 30.0f));
  TEST_ASSERT_EQUAL_INT(50, map_distance_to_level_pct(75.0f, 120.0f, 30.0f));
  TEST_ASSERT_EQUAL_INT(0, map_distance_to_level_pct(150.0f, 120.0f, 30.0f));
  TEST_ASSERT_EQUAL_INT(100, map_distance_to_level_pct(10.0f, 120.0f, 30.0f));
}

int main(void) {
  UNITY_BEGIN();
  RUN_TEST(test_shared_crc16_modbus_vector);
  RUN_TEST(test_shared_rs485_constants);
  RUN_TEST(test_tank_level_mapping_clamps_bounds);
  return UNITY_END();
}
