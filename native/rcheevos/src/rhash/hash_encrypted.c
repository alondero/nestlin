#include "rc_hash_internal.h"

#include "../rc_compat.h"

#include "aes.h"


static rc_hash_3ds_get_cia_normal_key_func _3ds_get_cia_normal_key_func = NULL;
static rc_hash_3ds_get_ncch_normal_keys_func _3ds_get_ncch_normal_keys_func = NULL;

void rc_hash_reset_iterator_encrypted(rc_hash_iterator_t* iterator)
{
  iterator->callbacks.encryption.get_3ds_cia_normal_key = _3ds_get_cia_normal_key_func;
  iterator->callbacks.encryption.get_3ds_ncch_normal_keys = _3ds_get_ncch_normal_keys_func;
}

void rc_hash_init_3ds_get_cia_normal_key_func(rc_hash_3ds_get_cia_normal_key_func func)
{
  _3ds_get_cia_normal_key_func = func;
}

void rc_hash_init_3ds_get_ncch_normal_keys_func(rc_hash_3ds_get_ncch_normal_keys_func func)
{
  _3ds_get_ncch_normal_keys_func = func;
}


static int rc_hash_nintendo_3ds_ncch(md5_state_t* md5, void* file_handle, uint8_t header[0x200],
  struct AES_ctx* cia_aes, const rc_hash_iterator_t* iterator)
{
  struct AES_ctx ncch_aes;
  uint8_t* hash_buffer;
  uint64_t exefs_offset, exefs_real_size;
  uint32_t exefs_buffer_size;
  uint8_t primary_key[AES_KEYLEN], secondary_key[AES_KEYLEN];
  uint8_t fixed_key_flag, no_crypto_flag, seed_crypto_flag;
  uint8_t crypto_method, secondary_key_x_slot;
  uint16_t ncch_version;
  uint32_t i;
  uint8_t primary_key_y[AES_KEYLEN], program_id[sizeof(uint64_t)];
  uint8_t iv[AES_BLOCKLEN], cia_iv[AES_BLOCKLEN];
  uint8_t exefs_section_name[8];
  uint64_t exefs_section_offset, exefs_section_size;

  exefs_offset = ((uint32_t)header[0x1A3] << 24) | (header[0x1A2] << 16) | (header[0x1A1] << 8) | header[0x1A0];
  exefs_real_size = ((uint32_t)header[0x1A7] << 24) | (header[0x1A6] << 16) | (header[0x1A5] << 8) | header[0x1A4];

  exefs_offset *= 0x200;
  exefs_real_size *= 0x200;

  if (exefs_real_size > MAX_BUFFER_SIZE)
    exefs_buffer_size = MAX_BUFFER_SIZE;
  else
    exefs_buffer_size = (uint32_t)exefs_real_size;

  if (exefs_offset == 0 || exefs_real_size == 0)
    return rc_hash_iterator_error(iterator, "ExeFS was not available");

  fixed_key_flag = header[0x188 + 7] & 0x01;
  no_crypto_flag = header[0x188 + 7] & 0x04;
  seed_crypto_flag = header[0x188 + 7] & 0x20;

  ncch_version = (header[0x113] << 8) | header[0x112];

  if (no_crypto_flag == 0) {
    rc_hash_iterator_verbose(iterator, "Encrypted NCCH detected");

    if (fixed_key_flag != 0) {
      memset(primary_key, 0, sizeof(primary_key));
      memset(secondary_key, 0, sizeof(secondary_key));
      rc_hash_iterator_verbose(iterator, "Using fixed key crypto");
    }
    else {
      if (iterator->callbacks.encryption.get_3ds_ncch_normal_keys == NULL)
        return rc_hash_iterator_error(iterator, "An encrypted NCCH was detected, but the NCCH normal keys callback was not set");

      memcpy(primary_key_y, header, sizeof(primary_key_y));

      crypto_method = header[0x188 + 3];

      switch (crypto_method) {
        case 0x00:
          rc_hash_iterator_verbose(iterator, "Using NCCH crypto method v1");
          secondary_key_x_slot = 0x2C;
          break;
        case 0x01:
          rc_hash_iterator_verbose(iterator, "Using NCCH crypto method v2");
          secondary_key_x_slot = 0x25;
          break;
        case 0x0A:
          rc_hash_iterator_verbose(iterator, "Using NCCH crypto method v3");
          secondary_key_x_slot = 0x18;
          break;
        case 0x0B:
          rc_hash_iterator_verbose(iterator, "Using NCCH crypto method v4");
          secondary_key_x_slot = 0x1B;
          break;
        default:
          return rc_hash_iterator_error_formatted(iterator, "Invalid crypto method %02X", (unsigned)crypto_method);
      }

      if (seed_crypto_flag != 0) {
        rc_hash_iterator_verbose(iterator, "Using seed crypto");
        memcpy(program_id, &header[0x118], sizeof(program_id));
      }

      if (iterator->callbacks.encryption.get_3ds_ncch_normal_keys(primary_key_y, secondary_key_x_slot, seed_crypto_flag != 0 ? program_id : NULL, primary_key, secondary_key) == 0)
        return rc_hash_iterator_error(iterator, "Could not obtain NCCH normal keys");
    }

    switch (ncch_version) {
      case 0:
      case 2:
        rc_hash_iterator_verbose(iterator, "Detected NCCH version 0/2");
        for (i = 0; i < 8; i++) {
          iv[7 - i] = header[0x108 + i];
        }

        iv[8] = 2;

        memset(&iv[9], 0, sizeof(iv) - 9);
        break;

      case 1:
        rc_hash_iterator_verbose(iterator, "Detected NCCH version 1");
        for (i = 0; i < 8; i++) {
          iv[i] = header[0x108 + i];
        }

        memset(&iv[8], 0, 4);

        iv[12] = (exefs_offset >> 24) & 0xFF;
        iv[13] = (exefs_offset >> 16) & 0xFF;
        iv[14] = (exefs_offset >> 8) & 0xFF;
        iv[15] = exefs_offset & 0xFF;
        break;

      default:
        return rc_hash_iterator_error_formatted(iterator, "Invalid NCCH version %04X", (unsigned)ncch_version);
    }
  }

  exefs_offset -= 0x200;

  if (cia_aes) {

    rc_file_seek(iterator, file_handle, (int64_t)exefs_offset - AES_BLOCKLEN, SEEK_CUR);
    if (rc_file_read(iterator, file_handle, cia_iv, AES_BLOCKLEN) != AES_BLOCKLEN)
      return rc_hash_iterator_error(iterator, "Could not read NCCH data");

    AES_ctx_set_iv(cia_aes, cia_iv);
  }
  else {
    rc_file_seek(iterator, file_handle, (int64_t)exefs_offset, SEEK_CUR);
  }

  hash_buffer = (uint8_t*)malloc(exefs_buffer_size);
  if (!hash_buffer)
    return rc_hash_iterator_error_formatted(iterator, "Failed to allocate %u bytes", (unsigned)exefs_buffer_size);

  memset(&header[0x114], 0, 4);
  header[0x188 + 3] = 0;
  header[0x188 + 7] &= ~(0x20 | 0x04 | 0x01);

  rc_hash_iterator_verbose(iterator, "Hashing 512 byte NCCH header");
  md5_append(md5, header, 0x200);

  rc_hash_iterator_verbose_formatted(iterator, "Hashing %u bytes for ExeFS (at NCCH offset %08X%08X)",
    (unsigned)exefs_buffer_size, (unsigned)(exefs_offset >> 32), (unsigned)exefs_offset);

  if (rc_file_read(iterator, file_handle, hash_buffer, exefs_buffer_size) != exefs_buffer_size) {
    free(hash_buffer);
    return rc_hash_iterator_error(iterator, "Could not read ExeFS data");
  }

  if (cia_aes) {
    rc_hash_iterator_verbose(iterator, "Performing CIA decryption for ExeFS");
    AES_CBC_decrypt_buffer(cia_aes, hash_buffer, exefs_buffer_size);
  }

  if (no_crypto_flag == 0) {
    rc_hash_iterator_verbose(iterator, "Performing NCCH decryption for ExeFS");

    AES_init_ctx_iv(&ncch_aes, primary_key, iv);
    AES_CTR_xcrypt_buffer(&ncch_aes, hash_buffer, 0x200);

    for (i = 0; i < 8; i++) {
      memcpy(exefs_section_name, &hash_buffer[i * 16], sizeof(exefs_section_name));
      exefs_section_offset = ((uint32_t)hash_buffer[i * 16 + 11] << 24) | (hash_buffer[i * 16 + 10] << 16) | (hash_buffer[i * 16 + 9] << 8) | hash_buffer[i * 16 + 8];
      exefs_section_size = ((uint32_t)hash_buffer[i * 16 + 15] << 24) | (hash_buffer[i * 16 + 14] << 16) | (hash_buffer[i * 16 + 13] << 8) | hash_buffer[i * 16 + 12];

      if (exefs_section_size == 0)
        continue;

      if (exefs_section_offset & 0x1FF)
        return rc_hash_iterator_error(iterator, "ExeFS section offset is misaligned");

      exefs_section_offset += 0x200;

      if (exefs_section_offset + ((exefs_section_size + 0x1FF) & ~(uint64_t)0x1FF) > (uint64_t)exefs_real_size)
        return rc_hash_iterator_error(iterator, "ExeFS section would overflow");

      if (memcmp(exefs_section_name, "icon", 4) == 0 ||
          memcmp(exefs_section_name, "banner", 6) == 0) {
        exefs_section_size = (exefs_section_size + 0x1FF) & ~(uint64_t)0x1FF;
        AES_init_ctx(&ncch_aes, primary_key);
      }
      else {
        AES_init_ctx(&ncch_aes, secondary_key);
      }

      if (exefs_section_offset + exefs_section_size > exefs_buffer_size) {
        if (exefs_section_offset >= exefs_buffer_size)
          continue;

        exefs_section_size = exefs_buffer_size - exefs_section_offset;
      }

      exefs_section_name[7] = '\0';
      rc_hash_iterator_verbose_formatted(iterator, "Decrypting ExeFS file %s at ExeFS offset %08X with size %08X",
        (const char*)exefs_section_name, (unsigned)exefs_section_offset, (unsigned)exefs_section_size);

      AES_CTR_xcrypt_buffer(&ncch_aes, &hash_buffer[exefs_section_offset], exefs_section_size & ~(uint64_t)0xF);

      if (exefs_section_size & 0x1FF) {
        exefs_section_offset += exefs_section_size;
        exefs_section_size = 0x200 - (exefs_section_size & 0x1FF);

        rc_hash_iterator_verbose_formatted(iterator, "Decrypting ExeFS padding at ExeFS offset %08X with size %08X",
          (unsigned)exefs_section_offset, (unsigned)exefs_section_size);

        if (exefs_section_size & 0xF) {
          memcpy(iv, ncch_aes.Iv, sizeof(iv));
          exefs_section_offset &= ~(uint64_t)0xF;

          AES_CTR_xcrypt_buffer(&ncch_aes, &hash_buffer[exefs_section_offset], 0x10 - (exefs_section_size & 0xF));

          AES_init_ctx_iv(&ncch_aes, primary_key, iv);
          AES_CTR_xcrypt_buffer(&ncch_aes, &hash_buffer[exefs_section_offset], 0x10 - (exefs_section_size & 0xF));

          AES_ctx_set_iv(&ncch_aes, iv);
          exefs_section_size += 0x10 - (exefs_section_size & 0xF);
        }

        AES_init_ctx(&ncch_aes, primary_key);
        AES_CTR_xcrypt_buffer(&ncch_aes, &hash_buffer[exefs_section_offset], (size_t)exefs_section_size);
      }
    }
  }

  md5_append(md5, hash_buffer, exefs_buffer_size);

  free(hash_buffer);
  return 1;
}

static uint32_t rc_hash_nintendo_3ds_cia_signature_size(uint8_t header[0x200], const rc_hash_iterator_t* iterator)
{
  uint32_t signature_type;

  signature_type = ((uint32_t)header[0] << 24) | (header[1] << 16) | (header[2] << 8) | header[3];
  switch (signature_type) {
    case 0x010000:
    case 0x010003:
      return 0x200 + 0x3C;

    case 0x010001:
    case 0x010004:
      return 0x100 + 0x3C;

    case 0x010002:
    case 0x010005:
      return 0x3C + 0x40;

    default:
      return rc_hash_iterator_error_formatted(iterator, "Invalid signature type %08X", (unsigned)signature_type);
  }
}

static int rc_hash_nintendo_3ds_cia(md5_state_t* md5, void* file_handle, uint8_t header[0x200],
  const rc_hash_iterator_t* iterator)
{
  const uint32_t CIA_HEADER_SIZE = 0x2020;
  const uint64_t CIA_ALIGNMENT_MASK = 64 - 1;
  struct AES_ctx aes;
  uint8_t iv[AES_BLOCKLEN], normal_key[AES_KEYLEN], title_key[AES_KEYLEN], title_id[sizeof(uint64_t)];
  uint32_t cert_size, tik_size, tmd_size;
  int64_t cert_offset, tik_offset, tmd_offset, content_offset;
  uint32_t signature_size, i;
  uint16_t content_count;
  uint8_t common_key_index;

  cert_size = ((uint32_t)header[0x0B] << 24) | (header[0x0A] << 16) | (header[0x09] << 8) | header[0x08];
  tik_size = ((uint32_t)header[0x0F] << 24) | (header[0x0E] << 16) | (header[0x0D] << 8) | header[0x0C];
  tmd_size = ((uint32_t)header[0x13] << 24) | (header[0x12] << 16) | (header[0x11] << 8) | header[0x10];

  cert_offset = (CIA_HEADER_SIZE + CIA_ALIGNMENT_MASK) & ~CIA_ALIGNMENT_MASK;
  tik_offset = (cert_offset + cert_size + CIA_ALIGNMENT_MASK) & ~CIA_ALIGNMENT_MASK;
  tmd_offset = (tik_offset + tik_size + CIA_ALIGNMENT_MASK) & ~CIA_ALIGNMENT_MASK;
  content_offset = (tmd_offset + tmd_size + CIA_ALIGNMENT_MASK) & ~CIA_ALIGNMENT_MASK;


  rc_file_seek(iterator, file_handle, tmd_offset, SEEK_SET);
  if (rc_file_read(iterator, file_handle, header, 4) != 4)
    return rc_hash_iterator_error(iterator, "Could not read TMD signature type");

  signature_size = rc_hash_nintendo_3ds_cia_signature_size(header, iterator);
  if (signature_size == 0)
    return 0;

  rc_file_seek(iterator, file_handle, signature_size + 0x9E, SEEK_CUR);
  if (rc_file_read(iterator, file_handle, header, 2) != 2)
    return rc_hash_iterator_error(iterator, "Could not read TMD content count");

  content_count = (header[0] << 8) | header[1];

  rc_file_seek(iterator, file_handle, 0x9C4 - 0x9E - 2, SEEK_CUR);
  for (i = 0; i < content_count; i++) {
    if (rc_file_read(iterator, file_handle, header, 0x30) != 0x30)
      return rc_hash_iterator_error(iterator, "Could not read TMD content chunk");

    if (((header[4] << 8) | header[5]) == 0)
      break;

    content_offset += ((uint32_t)header[0xC] << 24) | (header[0xD] << 16) | (header[0xE] << 8) | header[0xF];
  }

  if (i == content_count)
    return rc_hash_iterator_error(iterator, "Could not find main content chunk in TMD");

  if ((header[7] & 1) == 0) {
    rc_file_seek(iterator, file_handle, content_offset, SEEK_SET);
    if (rc_file_read(iterator, file_handle, header, 0x200) != 0x200)
      return rc_hash_iterator_error(iterator, "Could not read NCCH header");

    if (memcmp(&header[0x100], "NCCH", 4) != 0)
      return rc_hash_iterator_error_formatted(iterator, "NCCH header was not at %08X%08X", (unsigned)(content_offset >> 32), (unsigned)content_offset);

    return rc_hash_nintendo_3ds_ncch(md5, file_handle, header, NULL, iterator);
  }

  if (iterator->callbacks.encryption.get_3ds_cia_normal_key == NULL)
    return rc_hash_iterator_error(iterator, "An encrypted CIA was detected, but the CIA normal key callback was not set");


  rc_file_seek(iterator, file_handle, tik_offset, SEEK_SET);
  if (rc_file_read(iterator, file_handle, header, 4) != 4)
    return rc_hash_iterator_error(iterator, "Could not read ticket signature type");

  signature_size = rc_hash_nintendo_3ds_cia_signature_size(header, iterator);
  if (signature_size == 0)
    return 0;

  rc_file_seek(iterator, file_handle, signature_size, SEEK_CUR);
  if (rc_file_read(iterator, file_handle, header, 0xB2) != 0xB2)
    return rc_hash_iterator_error(iterator, "Could not read ticket data");

  memcpy(title_key, &header[0x7F], sizeof(title_key));
  memcpy(title_id, &header[0x9C], sizeof(title_id));
  common_key_index = header[0xB1];

  if (common_key_index > 5)
    return rc_hash_iterator_error_formatted(iterator, "Invalid common key index %02X", (unsigned)common_key_index);

  if (iterator->callbacks.encryption.get_3ds_cia_normal_key(common_key_index, normal_key) == 0)
    return rc_hash_iterator_error_formatted(iterator, "Could not obtain common key %02X", (unsigned)common_key_index);

  memset(iv, 0, sizeof(iv));
  memcpy(iv, title_id, sizeof(title_id));
  AES_init_ctx_iv(&aes, normal_key, iv);

  AES_CBC_decrypt_buffer(&aes, title_key, sizeof(title_key));


  rc_file_seek(iterator, file_handle, content_offset, SEEK_SET);
  if (rc_file_read(iterator, file_handle, header, 0x200) != 0x200)
    return rc_hash_iterator_error(iterator, "Could not read NCCH header");

  memset(iv, 0, sizeof(iv));
  AES_init_ctx_iv(&aes, title_key, iv);
  AES_CBC_decrypt_buffer(&aes, header, 0x200);

  if (memcmp(&header[0x100], "NCCH", 4) != 0)
    return rc_hash_iterator_error_formatted(iterator, "NCCH header was not at %08X%08X", (unsigned)(content_offset >> 32), (unsigned)content_offset);

  return rc_hash_nintendo_3ds_ncch(md5, file_handle, header, &aes, iterator);
}

static int rc_hash_nintendo_3ds_3dsx(md5_state_t* md5, void* file_handle, uint8_t header[0x200], const rc_hash_iterator_t* iterator)
{
  uint8_t* hash_buffer;
  uint32_t header_size, reloc_header_size, code_size;
  int64_t code_offset;

  header_size = (header[5] << 8) | header[4];
  reloc_header_size = (header[7] << 8) | header[6];
  code_size = ((uint32_t)header[0x13] << 24) | (header[0x12] << 16) | (header[0x11] << 8) | header[0x10];

  code_offset = header_size + reloc_header_size * 3;

  if (code_size > MAX_BUFFER_SIZE)
    code_size = MAX_BUFFER_SIZE;

  hash_buffer = (uint8_t*)malloc(code_size);
  if (!hash_buffer)
    return rc_hash_iterator_error_formatted(iterator, "Failed to allocate %u bytes", (unsigned)code_size);

  rc_file_seek(iterator, file_handle, code_offset, SEEK_SET);

  rc_hash_iterator_verbose_formatted(iterator, "Hashing %u bytes for 3DSX (at %08X)", (unsigned)code_size, (unsigned)code_offset);

  if (rc_file_read(iterator, file_handle, hash_buffer, code_size) != code_size) {
    free(hash_buffer);
    return rc_hash_iterator_error(iterator, "Could not read 3DSX code segment");
  }

  md5_append(md5, hash_buffer, code_size);

  free(hash_buffer);
  return 1;
}

int rc_hash_nintendo_3ds(char hash[33], const rc_hash_iterator_t* iterator)
{
  md5_state_t md5;
  void* file_handle;
  uint8_t header[0x200];
  int64_t header_offset;

  file_handle = rc_file_open(iterator, iterator->path);
  if (!file_handle)
    return rc_hash_iterator_error(iterator, "Could not open file");

  rc_file_seek(iterator, file_handle, 0, SEEK_SET);

  if (rc_file_read(iterator, file_handle, header, sizeof(header)) != sizeof(header)) {
    rc_file_close(iterator, file_handle);
    return rc_hash_iterator_error(iterator, "Could not read 3DS ROM header");
  }

  md5_init(&md5);

  if (memcmp(&header[0x100], "NCSD", 4) == 0) {
    header_offset = ((uint32_t)header[0x123] << 24) | (header[0x122] << 16) | (header[0x121] << 8) | header[0x120];
    header_offset *= 0x200;

    rc_hash_iterator_verbose(iterator, "Hashing 512 byte NCSD header");
    md5_append(&md5, header, sizeof(header));

    rc_hash_iterator_verbose_formatted(iterator,
      "Detected NCSD header, seeking to NCCH partition at %08X%08X",
      (unsigned)(header_offset >> 32), (unsigned)header_offset);

    rc_file_seek(iterator, file_handle, header_offset, SEEK_SET);
    if (rc_file_read(iterator, file_handle, header, sizeof(header)) != sizeof(header)) {
      rc_file_close(iterator, file_handle);
      return rc_hash_iterator_error(iterator, "Could not read 3DS NCCH header");
    }

    if (memcmp(&header[0x100], "NCCH", 4) != 0) {
      rc_file_close(iterator, file_handle);
      return rc_hash_iterator_error_formatted(iterator, "3DS NCCH header was not at %08X%08X", (unsigned)(header_offset >> 32), (unsigned)header_offset);
    }
  }

  if (memcmp(&header[0x100], "NCCH", 4) == 0) {
    if (rc_hash_nintendo_3ds_ncch(&md5, file_handle, header, NULL, iterator)) {
      rc_file_close(iterator, file_handle);
      return rc_hash_finalize(iterator, &md5, hash);
    }

    rc_file_close(iterator, file_handle);
    return rc_hash_iterator_error(iterator, "Failed to hash 3DS NCCH container");
  }


  if (header[0] == 0x20 && header[1] == 0x20 && header[2] == 0x00 && header[3] == 0x00) {
    rc_hash_iterator_verbose(iterator, "Detected CIA, attempting to find executable NCCH");

    if (rc_hash_nintendo_3ds_cia(&md5, file_handle, header, iterator)) {
      rc_file_close(iterator, file_handle);
      return rc_hash_finalize(iterator, &md5, hash);
    }

    rc_file_close(iterator, file_handle);
    return rc_hash_iterator_error(iterator, "Failed to hash 3DS CIA container");
  }

  if (memcmp(&header[0], "3DSX", 4) == 0) {
    rc_hash_iterator_verbose(iterator, "Detected 3DSX");

    if (rc_hash_nintendo_3ds_3dsx(&md5, file_handle, header, iterator)) {
      rc_file_close(iterator, file_handle);
      return rc_hash_finalize(iterator, &md5, hash);
    }

    rc_file_close(iterator, file_handle);
    return rc_hash_iterator_error(iterator, "Failed to hash 3DS 3DSX container");
  }

  if (memcmp(&header[0], "\x7f\x45\x4c\x46", 4) == 0) {
    rc_hash_iterator_verbose(iterator, "Detected AXF/ELF file, hashing entire file");

    rc_file_close(iterator, file_handle);
    return rc_hash_whole_file(hash, iterator);
  }

  rc_file_close(iterator, file_handle);
  return rc_hash_iterator_error(iterator, "Not a 3DS ROM");
}
