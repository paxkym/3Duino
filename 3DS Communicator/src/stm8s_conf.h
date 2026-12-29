#ifndef __STM8S_CONF_H
#define __STM8S_CONF_H

/* SPL modules used by this project */
#include "stm8s_clk.h"
#include "stm8s_gpio.h"
#include "stm8s_tim4.h"
#include "stm8s_uart3.h"

/* Uncomment to enable SPL parameter checking (needs an assert_failed() implementation) */
/* #define USE_FULL_ASSERT */

#ifdef USE_FULL_ASSERT
  #define assert_param(expr) ((expr) ? (void)0 : assert_failed((uint8_t *)__FILE__, __LINE__))
  void assert_failed(uint8_t *file, uint32_t line);
#else
  #define assert_param(expr) ((void)0)
#endif

#endif /* __STM8S_CONF_H */
