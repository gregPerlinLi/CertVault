package com.gregperlinli.certvault.service.interfaces;

import com.gregperlinli.certvault.domain.dto.CaBindingDTO;
import com.gregperlinli.certvault.domain.dto.CaInfoDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.CaBinding;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * Allocate CA Users Service
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
public interface ICaBindingService extends IService<CaBinding> {

    /**
     * Create a new CA binding
     *
     * @param caBindingDTO CA binding information
     * @param operator who asks: the owner of the CA or a superadmin
     * @return true if the CA binding is created successfully
     */
    Boolean newBinding(CaBindingDTO caBindingDTO, String operator);

    /**
     * Create multiple CA bindings
     *
     * @param caBindingDTOs CA binding information
     * @param operator who asks: the owner of the CA or a superadmin
     * @return true if the CA bindings are created successfully
     * @throws Exception if the CA binding information is invalid
     */
    Boolean newBindings(List<CaBindingDTO> caBindingDTOs, String operator) throws Exception;

    /**
     * Delete a CA binding
     *
     * @param caBindingDTO CA binding information
     * @param operator who asks: the owner of the CA or a superadmin
     * @return true if the CA binding is deleted successfully
     */
    Boolean deleteBinding(CaBindingDTO caBindingDTO, String operator);

    /**
     * Delete multiple CA bindings
     *
     * @param caBindingDTOs CA binding information
     * @param operator who asks: the owner of the CA or a superadmin
     * @return true if the CA bindings are deleted successfully
     * @throws Exception if the CA binding information is invalid
     */
    Boolean deleteBindings(List<CaBindingDTO> caBindingDTOs, String operator) throws Exception;


    /**
     * Count all ca certificates bound to user
     *
     * @param username username
     * @return ca certificates count
     */
    Long countBoundCa(String username);

}
