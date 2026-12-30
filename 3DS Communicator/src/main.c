/*
 * 3DS cartridge bus reader - port of the Arduino sketch to
 * NUCLEO-8S207K8 (STM8S207K8) using the STM8 SPL.
 *
 * Pin mapping (Arduino Nano header -> STM8 pin):
 *   D2  PD0  CLK        D6  PC3  DATA0     D10 PE5  DATA4
 *   D3  PC1  RCS        D7  PA1  DATA1     D11 PC6  DATA5
 *   D4  PD2  RST        D8  PA2  DATA2     D12 PC7  DATA6
 *   D5  PC2  ECS        D9  PC4  DATA3     D13 PC5  DATA7
 *
 * Serial output: UART3 (PD5 TX / PD6 RX) -> ST-LINK virtual COM port, 1000000 baud.
 */

#include <stddef.h>
#include "stm8s.h"

/* The ST-LINK VCP does not reset the board when the terminal is opened, so
 * wait a moment at startup to give you time to open the serial monitor.
 * (Or just press the reset button B1 after opening it.) */
#ifndef STARTUP_DELAY_MS
#define STARTUP_DELAY_MS 3000
#endif
#define MASTER_DELAY_US 1


/* -------------------- Pin assignments -------------------- */

typedef struct {
  GPIO_TypeDef *port;
  GPIO_Pin_TypeDef pin;
} Pin;

static const Pin PIN_CLK = { GPIOD, GPIO_PIN_0 };  /* D2  */
static const Pin PIN_RCS = { GPIOC, GPIO_PIN_1 };  /* D3  */
static const Pin PIN_RST = { GPIOD, GPIO_PIN_2 };  /* D4  */
static const Pin PIN_ECS = { GPIOC, GPIO_PIN_2 };  /* D5  */

static const Pin DATA_PINS[8] = {
  { GPIOC, GPIO_PIN_3 },  /* D6  */
  { GPIOA, GPIO_PIN_1 },  /* D7  */
  { GPIOA, GPIO_PIN_2 },  /* D8  */
  { GPIOC, GPIO_PIN_4 },  /* D9  */
  { GPIOE, GPIO_PIN_5 },  /* D10 */
  { GPIOC, GPIO_PIN_6 },  /* D11 */
  { GPIOC, GPIO_PIN_7 },  /* D12 */
  { GPIOC, GPIO_PIN_5 }   /* D13 */
};

/* -------------------- Commands -------------------- */

static const uint8_t resetComm[8] = {
  0x9F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

static const uint8_t identComm[8] = {
  0x71, 0xC9, 0x3F, 0xE9, 0xBB, 0x0A, 0x3B, 0x18
};

static const uint8_t id1Comm[8] = {
  0x90, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

static const uint8_t id2Comm[8] = {
  0xA0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

static const uint8_t switchComm[8] = {
  0x3E, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

static const uint8_t headerComm[16] = {
  0x82, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
  0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

static const uint8_t encRekeyComm[16] = {
  0xfd, 0x02, 0xee, 0x35, 0x0e, 0x23, 0xd9, 0xd7, 0x56, 0x56, 0xdc, 0x35, 0x89, 0x4e, 0x28, 0xe5
};

static const uint8_t encId1Comm[16] = {
  0x92, 0xf2, 0xf5, 0xf1, 0x90, 0x52, 0x61, 0xbf, 0xb1, 0x3f, 0x91, 0x41, 0x08, 0x1a, 0xf0, 0x57  
};

static const uint8_t encId2Comm[16] = {
 0x27, 0x0c, 0xd5, 0x11, 0xb7, 0x51, 0x78, 0x80, 0x00, 0x7e, 0x4c, 0xec, 0xf0, 0xd1, 0xd7, 0x84
};

static const uint8_t refreshComm[16] = {
  0x8a, 0xb0, 0x8c, 0x2c, 0x9d, 0xa1, 0xda, 0x31, 0xe1, 0x2e, 0x97, 0x1d, 0xb2, 0xff, 0x92, 0x65
};

static const uint8_t readROMComm1[16] = {
  /* BF address 0x0000 */
  0xc2, 0x90, 0x33, 0x3a, 0xfc, 0x25, 0x92, 0x12, 0xe6, 0xa9, 0x08, 0x66, 0x49, 0x9b, 0x52, 0x98
};

static const uint8_t readROMComm2[16] = {
  /* BF 00 00 00 00 40 00 00 00 00 00 00 00 00 00 00 00 */
  0x31, 0x04, 0xa6, 0xea, 0xa6, 0xc5, 0x43, 0xa5, 0x5b, 0xb7, 0x4c, 0x72, 0x5f, 0xf9, 0xcd, 0x6d
};

static const uint8_t readROMRefreshComm[16] = {
  0x3f, 0xb5, 0x74, 0x99, 0x09, 0x7f, 0xd7, 0xd1, 0x08, 0xd9, 0x7b, 0xfe, 0x39, 0x9b, 0x96, 0x03
};
// static const uint8_t readROMComm3[16] = {
//   0xc2, 0x90, 0x33, 0x3a, 0xfc, 0x25, 0x92, 0x12, 
//   0xe6, 0xa9, 0x08, 0x66, 0x49, 0x9b, 0x52, 0x98
// };
/* -------------------- Response storage -------------------- */

static uint8_t initialData[512];
static uint8_t readROM[512];
static uint8_t readROM2[512];

static uint8_t id1Response[4];
static uint8_t id2Response[4];
static uint8_t encryptedId1Response[4];
static uint8_t encryptedId2Response[4];



/* -------------------- Small helpers (replace Arduino API) -------------------- */

static void pinHigh(const Pin *p) { GPIO_WriteHigh(p->port, p->pin); }
static void pinLow(const Pin *p)  { GPIO_WriteLow(p->port, p->pin); }

/* TIM4 free-runs at 1 MHz (16 MHz / 16), 8-bit, so it wraps every 256 us. */
static void timerInit(void) {
  CLK_PeripheralClockConfig(CLK_PERIPHERAL_TIMER4, ENABLE);
  TIM4_TimeBaseInit(TIM4_PRESCALER_16, 255);
  TIM4_Cmd(ENABLE);
}

/* Delay of 1..200 microseconds. */
static void delayMicroseconds(uint8_t us) {
  uint8_t start = TIM4->CNTR;
  while ((uint8_t)(TIM4->CNTR - start) < us) {
  }
}

static void delay(uint16_t ms) {
  uint16_t i;
  for (i = 0; i < ms; i++) {
    delayMicroseconds(250);
    delayMicroseconds(250);
    delayMicroseconds(250);
    delayMicroseconds(250);
  }
}

/* -------------------- Serial (UART3) -------------------- */

static void serialBegin(uint32_t baud) {
  UART3_DeInit();
  UART3_Init(baud,
             UART3_WORDLENGTH_8D,
             UART3_STOPBITS_1,
             UART3_PARITY_NO,
             UART3_MODE_TXRX_ENABLE);
  UART3_Cmd(ENABLE);
}

static void serialWrite(uint8_t c) {
  while (UART3_GetFlagStatus(UART3_FLAG_TXE) == RESET) {
  }
  UART3_SendData8(c);
}

static void serialPrint(const char *s) {
  while (*s) {
    serialWrite((uint8_t)*s++);
  }
}

static void serialPrintln(const char *s) {
  serialPrint(s);
  serialPrint("\r\n");
}

/* Print a byte in decimal (like Serial.print(uint8_t)). */
static void serialPrintDec(uint8_t v) {
  if (v >= 100) {
    serialWrite('0' + v / 100);
    v %= 100;
    serialWrite('0' + v / 10);
  } else if (v >= 10) {
    serialWrite('0' + v / 10);
  }
  serialWrite('0' + v % 10);
}

static void printHex(uint8_t value) {
  static const char hex[] = "0123456789ABCDEF";
  int index = value;
  serialWrite(hex[index >> 4]);
  serialWrite(hex[index & 0x0F]);
}

static uint8_t serialRead(uint8_t *c) {
  if (UART3_GetFlagStatus(UART3_FLAG_RXNE) == RESET) {
    return 0;
  }

  *c = UART3_ReceiveData8();
  return 1;
}

static uint8_t hexDigitValue(uint8_t c) {
  if (c >= '0' && c <= '9') {
    return (uint8_t)(c - '0');
  }
  if (c >= 'a' && c <= 'f') {
    return (uint8_t)(c - 'a' + 10);
  }
  if (c >= 'A' && c <= 'F') {
    return (uint8_t)(c - 'A' + 10);
  }
  return 0xFF;
}

static uint16_t parseNumber(const char *text, uint8_t length) {
  uint16_t value = 0;
  uint8_t i;
  uint8_t digit;

  if (length > 2 && text[0] == '0' &&
      (text[1] == 'x' || text[1] == 'X')) {
    for (i = 2; i < length; i++) {
      digit = hexDigitValue((uint8_t)text[i]);
      if (digit == 0xFF || value > 0xFFF) {
        return 0xFFFF;
      }
      value = (uint16_t)((value << 4) | digit);
    }
    return value;
  }

  for (i = 0; i < length; i++) {
    if (text[i] < '0' || text[i] > '9' || value > 6553) {
      return 0xFFFF;
    }
    value = (uint16_t)(value * 10 + (text[i] - '0'));
  }
  return value;
}

static uint8_t parseCommand(
  const char *text,
  uint8_t length,
  uint8_t *command,
  uint8_t *commandLength)
{
  uint8_t i;
  uint8_t high;
  uint8_t low;

  if (length == 0 || (length & 1) != 0 || length > 32) {
    return 0;
  }

  for (i = 0; i < length / 2; i++) {
    high = hexDigitValue((uint8_t)text[i * 2]);
    low = hexDigitValue((uint8_t)text[i * 2 + 1]);
    if (high == 0xFF || low == 0xFF) {
      return 0;
    }
    command[i] = (uint8_t)((high << 4) | low);
  }

  *commandLength = (uint8_t)(length / 2);
  return 1;
}

static uint8_t transferCommand(
  const uint8_t *command,
  uint8_t commandLength,
  uint16_t responseLength,
  uint8_t *captureBuffer,
  uint16_t captureLength,
  uint8_t binaryOutput);

static void interactiveSerialLoop(void) {
  char line[96];
  uint8_t lineLength = 0;
  uint8_t c;
  uint8_t commaIndex = 0xFF;
  uint8_t i;
  uint8_t command[16];
  uint8_t commandLength;
  uint8_t response[512];
  uint16_t responseLength;
  uint8_t commandSucceeded;
  uint8_t binaryOutput;
  uint8_t responseTextIndex;

  serialPrintln("Serial command format: HEXCOMMAND,RESPONSE_BYTES");

  while (1) {
    if (!serialRead(&c)) {
      continue;
    }

    if (c == '\r' || c == '\n') {
      if (lineLength > 0) {
        if (lineLength == 5 &&
            line[0] == 'R' && line[1] == 'E' &&
            line[2] == 'S' && line[3] == 'E' && line[4] == 'T') {
          pinLow(&PIN_RST);
          delayMicroseconds(100);
          pinHigh(&PIN_RST);
          delayMicroseconds(100);

          transferCommand(resetComm, 8, 8192, NULL, 0, 0);
          transferCommand(identComm, 8, 0, NULL, 0, 0);
          transferCommand(id1Comm, 8, 4, NULL, 0, 0);
          transferCommand(id1Comm, 8, 4, NULL, 0, 0);
          transferCommand(id2Comm, 8, 4, NULL, 0, 0);
          transferCommand(switchComm, 8, 0, NULL, 0, 0);
          transferCommand(headerComm, 16, 512, response, sizeof(response), 0);
        } else {
          for (i = 0; i < lineLength; i++) {
            if (line[i] == ',') {
              commaIndex = i;
              break;
            }
          }

          if (commaIndex == 0xFF || commaIndex == 0 ||
              commaIndex + 1 == lineLength) {
            serialPrint("Invalid format len=");
            serialPrintDec(lineLength);
            serialPrintln("");
          } else if (!parseCommand(line, commaIndex, command, &commandLength)) {
            serialPrint("Invalid format len=");
            serialPrintDec(lineLength);
            serialPrintln("");
          } else {
            responseTextIndex = (uint8_t)(commaIndex + 1);
            binaryOutput = 0;
            if (line[responseTextIndex] == 'B') {
              binaryOutput = 1;
              responseTextIndex++;
            }
            responseLength = parseNumber(&line[responseTextIndex],
                                         (uint8_t)(lineLength - responseTextIndex));
            if (responseLength == 0xFFFF || responseLength > sizeof(response)) {
              serialPrintln("Invalid response length");
            } else if (binaryOutput && responseLength != 512) {
              serialPrintln("Binary responses require 512 bytes");
            } else {
              commandSucceeded = transferCommand(command, commandLength, responseLength,
                                                 response, sizeof(response), binaryOutput);
              if (commandSucceeded && responseLength == 0) {
                serialPrintln("@COMMAND_DONE");
              }
            }
          }
        }
      }

      lineLength = 0;
      commaIndex = 0xFF;
    } else if (c == ',' || ((c >= '0' && c <= '9') ||
                            (c >= 'a' && c <= 'f') ||
                            (c >= 'A' && c <= 'F') ||
                            c == 'R' || c == 'E' || c == 'S' || c == 'T' ||
                            c == 'x' || c == 'X')) {
      if (lineLength < sizeof(line)) {
        line[lineLength++] = (char)c;
      }
    }
  }
}

/* -------------------- Bus direction -------------------- */

static void setBusOutput(void) {
  uint8_t i;
  for (i = 0; i < 8; i++) {
    GPIO_Init(DATA_PINS[i].port, DATA_PINS[i].pin, GPIO_MODE_OUT_PP_LOW_FAST);
  }
}

static void setBusInput(void) {
  uint8_t i;
  for (i = 0; i < 8; i++) {
    GPIO_Init(DATA_PINS[i].port, DATA_PINS[i].pin, GPIO_MODE_IN_FL_NO_IT);
  }
}

/* -------------------- Byte transmission -------------------- */

static void sendByte(uint8_t value) {
  uint8_t bit;

  pinLow(&PIN_CLK);

  for (bit = 0; bit < 8; bit++) {
    if ((value >> bit) & 1) {
      pinHigh(&DATA_PINS[bit]);
    } else {
      pinLow(&DATA_PINS[bit]);
    }
  }
  delayMicroseconds(MASTER_DELAY_US);
  pinHigh(&PIN_CLK);
  delayMicroseconds(MASTER_DELAY_US);
}

/* -------------------- Byte reception -------------------- */

static uint8_t receiveByte(void) {
  uint8_t bit;
  uint8_t value = 0;
  pinLow(&PIN_CLK);

  delayMicroseconds(MASTER_DELAY_US);
  for (bit = 0; bit < 8; bit++) {
    if (GPIO_ReadInputPin(DATA_PINS[bit].port, DATA_PINS[bit].pin) != RESET) {
      value |= (uint8_t)(1 << bit);
    }
  }

  pinHigh(&PIN_CLK);
  delayMicroseconds(MASTER_DELAY_US);

  return value;
}

/* -------------------- Command transfer -------------------- */

static uint8_t transferCommand(
  const uint8_t *command,
  uint8_t commandLength,
  uint16_t responseLength,
  uint8_t *captureBuffer,
  uint16_t captureLength,
  uint8_t binaryOutput)
{
  uint16_t i;
  uint8_t value;
  uint8_t crc[4] = { 0, 0, 0, 0 };
  uint8_t emitBlockMarkers = 0;
  uint16_t printLength;

  setBusOutput();

  pinLow(&PIN_RCS);

  /* Transmit command. */
  for (i = 0; i < commandLength; i++) {
    sendByte(command[i]);
  }

  /* Every 16-byte CTRCARD command is followed by a ready/status byte.
   * This also applies to commands with no payload response, such as rekey. */
  if (commandLength == 16) {
    uint16_t statusAttempts = 4096;

    setBusInput();

    do {
      value = receiveByte();
    } while (value != 0x01 && --statusAttempts != 0);

    if (statusAttempts == 0) {
      serialPrintln("CTRCARD ready timeout");
      pinHigh(&PIN_RCS);
      return 0;
    }
    
  }

  /* Receive response, if requested. */
  if (responseLength > 0) {
    if (commandLength != 16) {
      setBusInput();
    }
    emitBlockMarkers = captureBuffer != NULL &&
                       captureLength >= responseLength;
    if (emitBlockMarkers && !binaryOutput) {
      serialPrint("@BLOCK_BEGIN\r\n");
    }
    for (i = 0; i < responseLength; i++) {
      value = receiveByte();

      if (captureBuffer != NULL && i < captureLength) {
        captureBuffer[i] = value;
      }
    }

    /* 512-byte CTRCARD data blocks are followed by a 4-byte CRC. */
    if (commandLength == 16 && responseLength == 512) {
      if (!binaryOutput) {
        serialPrint("@CRC_BEGIN ");
      }
      for (i = 0; i < 4; i++) {
        value = receiveByte();
        crc[i] = value;
        if (!binaryOutput) {
          printHex(value);
          serialWrite(' ');
        }
      }
      if (!binaryOutput) {
        serialPrint("@CRC_END\r\n");
      }
    }

    /* Print only after the complete transfer. */
    if (captureBuffer != NULL && binaryOutput && responseLength == 512) {
      serialPrint("@BIN_BEGIN\r\n");
      for (i = 0; i < 512; i++) {
        serialWrite(captureBuffer[i]);
      }
      for (i = 0; i < 4; i++) {
        serialWrite(crc[i]);
      }
      serialPrint("@BIN_END\r\n");
    } else if (captureBuffer != NULL) {
      printLength = (responseLength < captureLength) ? responseLength : captureLength;

      for (i = 0; i < printLength; i++) {
        printHex(captureBuffer[i]);
        serialWrite(' ');

        if ((i + 1) % 16 == 0) {
          serialPrint("\r\n");
        }
      }

      serialPrint("\r\n");
    }
  }

  pinHigh(&PIN_RCS);
  if (emitBlockMarkers && !binaryOutput) {
    serialPrint("@BLOCK_END\r\n");
  }
  return 1;
}

/* -------------------- Main -------------------- */

void main(void) {
  /* Default after reset is HSI/8 = 2 MHz; run at the full 16 MHz. */
  CLK_HSIPrescalerConfig(CLK_PRESCALER_HSIDIV1);

  timerInit();
  serialBegin(1000000);

  /* Control pins: push-pull outputs with their initial levels. */
  GPIO_Init(PIN_RCS.port, PIN_RCS.pin, GPIO_MODE_OUT_PP_HIGH_FAST);
  GPIO_Init(PIN_CLK.port, PIN_CLK.pin, GPIO_MODE_OUT_PP_LOW_FAST);
  GPIO_Init(PIN_ECS.port, PIN_ECS.pin, GPIO_MODE_OUT_PP_HIGH_FAST);
  GPIO_Init(PIN_RST.port, PIN_RST.pin, GPIO_MODE_OUT_PP_LOW_FAST);

  
  setBusOutput();
  pinLow(&PIN_RST);
  delay(STARTUP_DELAY_MS);
  delay(10);
  pinHigh(&PIN_RST);

  serialPrintln("Reset:");

  transferCommand(resetComm, 8, 0x2000, NULL, 0, 0);

  serialPrintln("\r\n3DS identification:");
  transferCommand(identComm, 8, 0, NULL, 0, 0);

  serialPrintln("\r\nID1:");
  transferCommand(id1Comm, 8, 4, id1Response, sizeof(id1Response), 0);

  serialPrintln("\r\nID2:");
  transferCommand(id2Comm, 8, 4, id2Response, sizeof(id2Response), 0);

  serialPrintln("\r\nSwitching to 16-byte mode:");
  transferCommand(switchComm, 8, 0, NULL, 0, 0);

  serialPrintln("\r\nInitial data:");
  transferCommand(headerComm, 16, 512, initialData, sizeof(initialData), 0);

  serialPrintln("\r\nEncrypted rekey:");
  transferCommand(encRekeyComm, 16, 0, NULL, 0, 0);

  serialPrintln("\r\nEncrypted ID1:");
  transferCommand(encId1Comm, 16, 4, encryptedId1Response,
                  sizeof(encryptedId1Response), 0);

  serialPrintln("\r\nEncrypted ID2:");
  transferCommand(encId2Comm, 16, 4, encryptedId2Response,
                  sizeof(encryptedId2Response), 0);

  serialPrintln("\r\nRefresh:");
  transferCommand(refreshComm, 16, 0, NULL, 0, 0);

  serialPrintln("\r\nLine:");
  transferCommand(readROMComm1, 16, 512, readROM, sizeof(readROM), 0);
  
  serialPrintln("\r\nLine:");
  transferCommand(readROMRefreshComm, 16, 0, NULL, 0, 0);
  transferCommand(readROMComm2, 16, 512, readROM2, sizeof(readROM2), 0);
  // transferCommand(readROMComm3, 16, 512, readROM, sizeof(readROM), 0);


  serialPrintln("\r\nDone.");
  interactiveSerialLoop();
}
