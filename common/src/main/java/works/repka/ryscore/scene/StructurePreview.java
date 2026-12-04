package works.repka.ryscore.scene;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Превью многоблочной структуры в рецепте (1.21). Мод, который показывает постройку своей машины рецептом JEI, делает
 * объект рецепта реализацией этого интерфейса, и просмотрщик семьи (RYSIndex) рисует его своим видом сцены
 * ({@link SceneView}: вращение, приближение, показ по слоям, смена вариантов блока) вместо картинки категории.
 * Без просмотрщика рецепт рисует сама категория мода, как обычно.
 *
 * <p>Правила контракта:
 * <ul>
 *   <li>Методы зовутся из главного потока клиента, ответ готов сразу и не меняется у одного объекта.</li>
 *   <li>Координаты блоков любые: просмотрщик сам сдвигает сцену к нулю.</li>
 *   <li>Тексты готовыми {@link Component} на языке игрока.</li>
 * </ul>
 */
public interface StructurePreview {
    /** Id превью: по нему просмотрщик отличает один рецепт от другого (закладки, повтор в истории). */
    ResourceLocation previewId();

    /**
     * Блоки по клеткам. Где подходят несколько блоков, все варианты по порядку: первый виден сразу, остальные
     * сменяются по кругу. Пустых списков и воздуха нет.
     */
    Map<BlockPos, List<BlockState>> previewBlocks();

    /** Что нужно на постройку: по ячейке на место, в ячейке варианты, количество в размере стопки. */
    List<List<ItemStack>> previewMaterials();

    /** Что получится: предмет машины. Пустой, если его нет. */
    default ItemStack previewResult() {
        return ItemStack.EMPTY;
    }

    /** Короткая подпись над сценой (например, ступень постройки) или {@code null}. */
    @Nullable
    default Component previewCaption() {
        return null;
    }
}
