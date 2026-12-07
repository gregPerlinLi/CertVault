import type { LoginRecordDTO } from "@/api/types";

export const b64ToU8Arr = (b64: string) => {
  const bin = window.atob(b64);
  const ret = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    ret[i] = bin.charCodeAt(i);
  }
  return ret;
};

export const saveFile = (filename: string, data: Blob) => {
  const url = URL.createObjectURL(data);
  const el = document.createElement("a");
  el.download = filename;
  el.href = url;
  el.click();
  URL.revokeObjectURL(url);
};

export const parseIpRegion = (dto: LoginRecordDTO) => {
  const arr = [dto.region, dto.province, dto.city]
    .map((s) => s.trim())
    .filter((s) => s.length > 0 && s !== "Unknown");
  return arr.length === 0 ? "Unknown" : arr.join(", ");
};

export const u8ArrToB64 = (arr: Uint8Array) => {
  let bin = "";
  for (let i = 0; i < arr.length; i += 0x8000) {
    bin += String.fromCharCode(...arr.subarray(i, i + 0x8000));
  }
  return window.btoa(bin);
};

/** BASE64 of the file's raw bytes (PEM text or binary DER/PFX) */
export const readFileAsB64 = async (file: Blob) =>
  u8ArrToB64(new Uint8Array(await file.arrayBuffer()));

/** BASE64 of an ASCII text such as a pasted PEM block */
export const textToB64 = (text: string) =>
  u8ArrToB64(new TextEncoder().encode(text));
