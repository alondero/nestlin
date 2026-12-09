#ifndef RC_UTIL_H
#define RC_UTIL_H

#include "rc_export.h"

#include <stddef.h>
#include <stdint.h>

RC_BEGIN_C_DECLS

typedef struct rc_buffer_chunk_t {
  uint8_t* write;
  uint8_t* end;
  uint8_t* start;
  struct rc_buffer_chunk_t* next;
}
rc_buffer_chunk_t;

typedef struct rc_buffer_t {
  struct rc_buffer_chunk_t chunk;
  uint8_t data[256];
}
rc_buffer_t;

void rc_buffer_init(rc_buffer_t* buffer);
void rc_buffer_destroy(rc_buffer_t* buffer);
uint8_t* rc_buffer_reserve(rc_buffer_t* buffer, size_t amount);
void rc_buffer_consume(rc_buffer_t* buffer, const uint8_t* start, uint8_t* end);
void* rc_buffer_alloc(rc_buffer_t* buffer, size_t amount);
char* rc_buffer_strcpy(rc_buffer_t* buffer, const char* src);
char* rc_buffer_strncpy(rc_buffer_t* buffer, const char* src, size_t len);

uint32_t rc_djb2(const char* input);

void rc_format_md5(char checksum[33], const uint8_t digest[16]);

RC_END_C_DECLS

#endif
