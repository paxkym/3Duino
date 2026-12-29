#include <Arduino.h>

const int CLK = 2;
const int RCS = 3;
const int RST = 4;
const int ECS = 5;
const int D0 = 6;
const int D1 = 7;
const int D2 = 8;
const int D3 = 9;
const int D4 = 10;  // HOLD
const int D5 = 11;  // WP
const int D6 = 12;  // SO
const int D7 = 13;  // SI

// Function prototypes (required in .cpp files; the Arduino IDE adds these automatically for .ino)
void writeSPI(uint8_t data);
uint8_t readSPI();
void setOut();
void setIn();

void setup() {
  // Simple setup
  setOut();
  Serial.begin(250000);
  pinMode(CLK, OUTPUT);
  pinMode(RST, OUTPUT);
  pinMode(ECS, OUTPUT);
  pinMode(RCS, OUTPUT);
  pinMode(D6, INPUT);
  digitalWrite(RCS, HIGH);
  digitalWrite(ECS, HIGH);
  digitalWrite(RST, LOW);
  digitalWrite(RST, HIGH);

  Serial.println("Starting");
  digitalWrite(ECS, LOW);
  writeSPI(0x03);
  writeSPI(0);
  writeSPI(0);
  writeSPI(0);

  for (int i = 0; i < 10000; i++) {
    Serial.print((char)(readSPI()));
    Serial.print(" ");
    delayMicroseconds(100);
  }
}

// void writeSPI(uint8_t data){
//   // bool toWrite[8];

//   // for(int i = 0;i<8;i++){
//   // toWrite[i] = bitRead(data, i);
//   // }

//   for(int i = 0;i<8;i++){
//   digitalWrite(CLK, LOW);
//   digitalWrite(D7, (data >> i) & 1);
//   digitalWrite(CLK, HIGH);
//   // delay(1);
//   }
//   // digitalWrite(CLK, LOW);
// }

void writeSPI(uint8_t data) {
  for (int i = 7; i >= 0; i--) {
    digitalWrite(CLK, LOW);
    digitalWrite(D7, (data >> i) & 1);
    digitalWrite(CLK, HIGH);
  }
}

uint8_t readSPI() {
  uint8_t value = 0;

  for (int i = 7; i >= 0; i--) {
    digitalWrite(CLK, HIGH);
    bitWrite(value, i, digitalRead(D6));
    digitalWrite(CLK, LOW);
  }

  return value;
}

void setOut() {
  pinMode(D0, OUTPUT);
  pinMode(D1, OUTPUT);
  pinMode(D2, OUTPUT);
  pinMode(D3, OUTPUT);
  pinMode(D4, OUTPUT);
  pinMode(D5, OUTPUT);
  pinMode(D6, OUTPUT);
  pinMode(D7, OUTPUT);
}

void setIn() {
  pinMode(D0, INPUT);
  pinMode(D1, INPUT);
  pinMode(D2, INPUT);
  pinMode(D3, INPUT);
  pinMode(D4, INPUT);
  pinMode(D5, INPUT);
  pinMode(D6, INPUT);
  pinMode(D7, INPUT);
}

void loop() {
  // put your main code here, to run repeatedly:
}
