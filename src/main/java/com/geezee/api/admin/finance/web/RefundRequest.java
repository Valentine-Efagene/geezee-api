package com.geezee.api.admin.finance.web;

import com.geezee.api.admin.finance.domain.RefundCommand;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;
import static com.geezee.api.web.RequestFields.required;

public record RefundRequest(@Text @NotNull @Pattern(regexp = "(?i)[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}") String orderId,
        PatchField<Integer> productRefundKobo, PatchField<Integer> shippingRefundKobo,
        PatchField<Integer> productDeductionKobo, PatchField<Double> productDeductionPercent, PatchField<String> note,
        PatchField<String> method) {

    public RefundCommand command() {
        var product = optionalAmount(productRefundKobo, "productRefundKobo");
        var shipping = optionalAmount(shippingRefundKobo, "shippingRefundKobo");
        var fixed = optionalAmount(productDeductionKobo, "productDeductionKobo");
        var percent = productDeductionPercent == null ? null : productDeductionPercent.value();
        if (productDeductionPercent != null && (percent == null || percent < 0 || percent > 100))
            throw new BadRequestException("Invalid productDeductionPercent");
        String text = note == null ? null : required(note.value(), "note", 0, 2000);
        String refundMethod = method == null ? null : method.value();
        return new RefundCommand(orderId, product, shipping, fixed, percent, text, refundMethod);
    }

    private static Integer optionalAmount(PatchField<Integer> field, String name) {
        if (field == null) return null;
        var n = field.value();
        if (n == null || n < 0) throw new BadRequestException("Invalid " + name);
        return n;
    }

}
