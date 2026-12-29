package edu.campus.repair.common.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.time.Instant;

/** 库存接口与完工领用共用的数据契约。 */
public final class InventoryModels {
    /** 不实例化契约容器。 */
    private InventoryModels() {
    }

    /** 可选完工领用项，物品 ID 以字符串传输。 */
    public record MaterialCommand(String itemId, @JsonDeserialize(using = StrictInteger.class) Integer quantity) { }

    /** 经原工单详情授权后展示的实际用料快照。 */
    public record MaterialView(String name, String spec, String unit, int quantity) { }

    /** 在登记任何入库前创建零余额规格。 */
    public record ItemCreate(String skuCode, String name, String spec, String unit,
            @JsonDeserialize(using = StrictInteger.class) Integer lowThreshold) { }

    /** 版本必填；其余省略字段不修改，且不允许修改单位与编码。 */
    public record ItemPatch(@JsonDeserialize(using = StrictInteger.class) Integer metadataVersion, String name,
            String spec, @JsonDeserialize(using = StrictInteger.class) Integer lowThreshold, Boolean enabled) { }

    /** 当前管理员台账中的规格，余额只可通过流水改变。 */
    public record ItemView(String id, String skuCode, String name, String spec, String unit, int onHand,
            int lowThreshold, boolean enabled, boolean lowStock, int metadataVersion) { }

    /** 仅供当前受派且可完工的维修工选料，无阈值、流水、全库管理信息。 */
    public record ItemOption(String id, String name, String spec, String unit, int onHand) { }

    /** 手工变动命令，调用者对未确认结果必须使用原命令键重试。 */
    public record MovementCommand(String commandId, String itemId, String type,
            @JsonDeserialize(using = StrictInteger.class) Integer quantity, String reason, String originalMovementId) { }

    /** 对管理员展现的不可变流水，工单关联可为空。 */
    public record MovementView(String id, String itemId, String skuCode, String name, String spec, String unit,
            String type, String direction, int quantity, int beforeQty, int afterQty, String actorId, String actorName,
            Instant happenedAt, String reason, String ticketId, String ticketNo, String originalMovementId) { }

    /** 拒绝 Jackson 将小数或字符串悄悄转换为整数数量。 */
    public static final class StrictInteger extends JsonDeserializer<Integer> {
        /** 仅接受 JSON 整数字面量，超出整数范围同样拒绝。 */
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "必须提交 JSON 整数");
            }
            return parser.getIntValue();
        }
    }
}
