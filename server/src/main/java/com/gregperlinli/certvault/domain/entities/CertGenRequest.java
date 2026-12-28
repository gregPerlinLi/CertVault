package com.gregperlinli.certvault.domain.entities;

import com.gregperlinli.certvault.domain.dto.RequestCertDTO;
import lombok.*;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * Certificate Generate Request DTO
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code CertGenRequestDTO}
 * @date 2025/3/15 13:47
 */
@Accessors(chain = true)
@AllArgsConstructor
@NoArgsConstructor
@ToString
@Getter
@Setter
@Data
public class CertGenRequest {

    /**
     * CA Private Key with BASE64 encoding
     */
    private String caKey;

    /**
     * CA Certificate with BASE64 encoding
     */
    private String ca;

    /**
     * Key Size
     */
    private Integer keySize = 2048;

    /**
     * Country
     */
    private String country;

    /**
     * Province
     */
    private String province;

    /**
     * City
     */
    private String city;

    /**
     * Organization
     */
    private String organization;

    /**
     * Organizational Unit
     */
    private String organizationalUnit;

    /**
     * Common Name
     */
    private String commonName;

    /**
     * Email Address
     */
    private String emailAddress;

    /**
     * Subject Alternative Names
     */
    private List<SubjectAltName> subjectAltNames;

    /**
     * Expiry (day)
     */
    private Integer expiry;

    /**
     * Comment
     */
    private String comment;

    /**
     * Extensions to add and the UUID of the issuing CA (for its certificate URL)
     */
    private com.gregperlinli.certvault.certificate.CertExtensions.Options extensions =
            com.gregperlinli.certvault.certificate.CertExtensions.Options.NONE;
    private String caUuid;



    public CertGenRequest(RequestCertDTO requestCertDTO, String caKey, String ca, String emailAddress) {
        this.caKey = caKey;
        this.ca = ca;
        this.keySize = requestCertDTO.getKeySize();
        this.country = requestCertDTO.getCountry();
        this.province = requestCertDTO.getProvince();
        this.city = requestCertDTO.getCity();
        this.organization = requestCertDTO.getOrganization();
        this.organizationalUnit = requestCertDTO.getOrganizationalUnit();
        this.commonName = requestCertDTO.getCommonName();
        this.emailAddress = emailAddress;
        this.subjectAltNames = requestCertDTO.getSubjectAltNames();
        this.expiry = requestCertDTO.getExpiry();
        this.comment = requestCertDTO.getComment();
    }

}
