import * as v from "valibot";

export const signInSchema = v.object({
  username: v.pipe(v.string(), v.trim(), v.nonEmpty()),
  password: v.pipe(v.string(), v.trim(), v.nonEmpty())
});

export const reqNewCertSchema = v.pipe(
  v.object({
    country: v.pipe(v.string(), v.trim(), v.regex(/^[A-Z]{2}$/)),
    province: v.pipe(v.string(), v.trim(), v.nonEmpty()),
    city: v.pipe(v.string(), v.trim(), v.nonEmpty()),
    organization: v.pipe(v.string(), v.trim(), v.nonEmpty()),
    "organizational-unit": v.pipe(v.string(), v.trim(), v.nonEmpty()),
    "common-name": v.pipe(v.string(), v.trim(), v.nonEmpty()),
    comment: v.pipe(v.string(), v.trim(), v.nonEmpty())
  }),
  v.transform((obj) => ({
    country: obj.country,
    province: obj.province,
    city: obj.city,
    organization: obj.organization,
    organizationalUnit: obj["organizational-unit"],
    commonName: obj["common-name"],
    comment: obj.comment
  }))
);

/* Subject alternative names: types and value rules mirror the backend SubjectAltName */
export const sanTypes = [
  "DNS_NAME",
  "IP_ADDRESS",
  "URI",
  "EMAIL",
  "DIRECTORY_NAME",
  "EDI_PARTY_NAME"
] as const;
export type SanType = (typeof sanTypes)[number];

const sanRules: Record<SanType, RegExp> = {
  DNS_NAME: /^(\*\.)?[a-zA-Z0-9.-]+$/,
  IP_ADDRESS:
    /^(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}|([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4})$/,
  URI: /^https?:\/\/\S+$/,
  EMAIL: /^[^\s@]+@[^\s@]+$/,
  DIRECTORY_NAME: /^[A-Za-z.\d]+=[^,]+(,\s*[A-Za-z.\d]+=[^,]+)*$/,
  EDI_PARTY_NAME: /^[^=,]+=[^,]+,\s*[^=,]+=[^,]+$/
};
export const isValidSan = (type: SanType, value: string) =>
  sanRules[type].test(value.trim());
