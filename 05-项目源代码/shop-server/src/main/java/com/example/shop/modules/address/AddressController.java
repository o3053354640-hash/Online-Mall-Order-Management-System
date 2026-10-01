package com.example.shop.modules.address;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.shop.common.BizException;
import com.example.shop.common.Result;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.address.entity.Address;
import com.example.shop.modules.address.mapper.AddressMapper;
import com.example.shop.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequestMapping("/api/addresses")
public class AddressController {

    private final AddressMapper addressMapper;

    public AddressController(AddressMapper addressMapper) {
        this.addressMapper = addressMapper;
    }

    @GetMapping
    public Result<List<Address>> list() {
        SecurityUtils.requireRole(RoleEnum.USER);
        return Result.ok(addressMapper.selectList(new LambdaQueryWrapper<Address>()
                .eq(Address::getUserId, SecurityUtils.currentUserId())
                .orderByDesc(Address::getIsDefault).orderByDesc(Address::getId)));
    }

    @PostMapping
    @Transactional
    public Result<Address> create(@Valid @RequestBody AddressForm form) {
        SecurityUtils.requireRole(RoleEnum.USER);
        Address address = form.toEntity(null, SecurityUtils.currentUserId());
        if (form.isDefault != null && form.isDefault == 1) {
            clearDefault(address.getUserId());
            address.setIsDefault(1);
        }
        addressMapper.insert(address);
        return Result.ok(address);
    }

    @PutMapping("/{id}")
    @Transactional
    public Result<Address> update(@PathVariable Long id, @Valid @RequestBody AddressForm form) {
        SecurityUtils.requireRole(RoleEnum.USER);
        Address address = requireOwn(id);
        if (form.isDefault != null && form.isDefault == 1) {
            clearDefault(address.getUserId());
        }
        Address updated = form.toEntity(id, address.getUserId());
        updated.setIsDefault(form.isDefault != null && form.isDefault == 1 ? 1 : 0);
        addressMapper.updateById(updated);
        return Result.ok(addressMapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        SecurityUtils.requireRole(RoleEnum.USER);
        requireOwn(id);
        addressMapper.deleteById(id);
        return Result.ok();
    }

    private Address requireOwn(Long id) {
        Address address = addressMapper.selectById(id);
        if (address == null || !address.getUserId().equals(SecurityUtils.currentUserId())) {
            throw new BizException(404, "地址不存在");
        }
        return address;
    }

    private void clearDefault(Long userId) {
        addressMapper.update(null, new LambdaUpdateWrapper<Address>()
                .eq(Address::getUserId, userId).set(Address::getIsDefault, 0));
    }

    /**
     * 地址表单（类内静态，避免与实体混淆）。
     */
    public static class AddressForm {
        @NotBlank(message = "收货人不能为空")
        public String receiver;
        @NotBlank(message = "手机号不能为空")
        public String phone;
        @NotBlank(message = "省份不能为空")
        public String province;
        @NotBlank(message = "城市不能为空")
        public String city;
        @NotBlank(message = "区县不能为空")
        public String district;
        @NotBlank(message = "详细地址不能为空")
        public String detail;
        public Integer isDefault;

        Address toEntity(Long id, Long userId) {
            Address a = new Address();
            a.setId(id);
            a.setUserId(userId);
            a.setReceiver(receiver);
            a.setPhone(phone);
            a.setProvince(province);
            a.setCity(city);
            a.setDistrict(district);
            a.setDetail(detail);
            a.setIsDefault(isDefault != null && isDefault == 1 ? 1 : 0);
            return a;
        }
    }
}
