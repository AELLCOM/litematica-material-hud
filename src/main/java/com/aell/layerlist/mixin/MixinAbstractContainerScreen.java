package com.aell.layerlist.mixin;

import com.aell.layerlist.storage.SlotHighlighter;
import fi.dy.masa.malilib.render.GuiContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class MixinAbstractContainerScreen
{
    // 26.4: ячейки стали виджетами и рисуются после подписей уже без сдвига матрицы. Подсветка — сразу после
    // подписей: ещё в координатах окна (как и считает SlotHighlighter) и под предметами
    @Inject(
            method = "extractContents",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractLabels(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
                    shift = At.Shift.AFTER))
    private void layerlist_highlightSearchedSlots(GuiGraphicsExtractor graphics, CallbackInfo ci)
    {
        SlotHighlighter.render(GuiContext.fromGuiGraphics(graphics), (AbstractContainerScreen<?>) (Object) this);
    }

    // Панель материалов у открытого контейнера — до предмета на курсоре и до подсказки предмета
    // (её Screen выводит позже, extractDeferredElements): подсказка ложится поверх панели
    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractCarriedItem(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
            require = 0)
    private void layerlist_hudUnderTooltip(GuiGraphicsExtractor graphics, CallbackInfo ci)
    {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        com.aell.layerlist.hud.LayerHudRenderer.renderUnderTooltip(graphics, mouseX, mouseY);
        com.aell.layerlist.hud.LoomGuide.render(graphics, (net.minecraft.client.gui.screens.Screen) (Object) this);
        // Карточка узорного флага — поверх панелей: она у самой ячейки и перекрывает соседние
        com.aell.layerlist.hud.BannerCard.render(graphics, (net.minecraft.client.gui.screens.Screen) (Object) this, mouseX, mouseY);
    }

    // Подсказку предмета под открытой карточкой узорного флага гасит MixinSlotWidgetTooltip: с 26.4 подсказку
    // ставит сама ячейка-виджет, у экрана метода extractTooltip больше нет

    // ← → листают карточку узорного флага — до того, как экран сдвинет ими фокус кнопок; в поле ввода (поиск
    // творческого инвентаря, книга рецептов) стрелки остаются стрелками. 26.4: фокус экрана с книгой рецептов
    // стоит на самой книге, а не на её поле — «идёт ввод» узнаём у экрана (isInputCaptured), как сама игра
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist_bannerCardKeys(net.minecraft.client.input.KeyEvent event,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir)
    {
        net.minecraft.client.gui.screens.Screen self = (net.minecraft.client.gui.screens.Screen) (Object) this;

        if (! self.isInputCaptured() && ! (self.getFocused() instanceof net.minecraft.client.gui.components.EditBox)
                && com.aell.layerlist.hud.BannerCard.keyPressed(self, event.key()))
        {
            // 26.4: стрелка уже перевела игру в «ввод с клавиатуры» (курсор спрятан, наведение на ячейки
            // выключено) — карточка осталась бы без флага под курсором и закрылась. Клавишу забрала карточка,
            // перехода по ячейкам не было: возвращаем ввод мышью — и сейчас, и когда клавишу отпустят
            // (на отпускании игра включает «ввод с клавиатуры» ещё раз; см. BannerCard.register)
            com.aell.layerlist.hud.BannerCard.keepMouseInput(event.key());
            cir.setReturnValue(true);
        }
    }

    // Колёсико над узорным флагом или его карточкой — в BannerCard.register(): с 26.4 у экрана контейнера своего
    // mouseScrolled нет (прокрутку разбирают ячейки-виджеты), перехватываем её событием Fabric до экрана

    // Клавиша панели материалов (Y) в инвентаре и контейнерах — перед ванильной проверкой клавиши инвентаря:
    // поля ввода (поиск, книга рецептов) уже забрали своё нажатие, буква в поиске печатается как буква
    @Inject(method = "keyPressed",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;matches(Lnet/minecraft/client/input/KeyEvent;)Z",
                    ordinal = 0),
            cancellable = true, require = 0)
    private void layerlist_toggleHudKey(net.minecraft.client.input.KeyEvent event,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir)
    {
        if (com.aell.layerlist.input.InputHandler.toggleHudInScreen(event.key()))
        {
            cir.setReturnValue(true);
        }
    }

    // Esc / клавиша инвентаря во время переноса: окно закроется само, когда счёт сведётся с сервером
    // (иначе стопка с курсора ушла бы игроку целиком)
    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist_holdCloseForTransfer(CallbackInfo ci)
    {
        if (com.aell.layerlist.hud.TransferButton.holdClose((net.minecraft.client.gui.screens.Screen) (Object) this))
        {
            ci.cancel();
        }
    }

    // Кнопка «Перенести всё необходимое» над панелью — до слотов экрана: под ней их нет, но
    // щелчок мимо окна контейнера экран счёл бы выбросом предмета
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private void layerlist_transferButton(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir)
    {
        // Карточка узорного флага лежит поверх всего — её щелчок первый
        if (com.aell.layerlist.hud.BannerCard.mouseClicked((net.minecraft.client.gui.screens.Screen) (Object) this,
                event.x(), event.y(), event.button())
                || com.aell.layerlist.hud.TransferButton.mouseClicked((net.minecraft.client.gui.screens.Screen) (Object) this,
                        event.x(), event.y(), event.button()))
        {
            cir.setReturnValue(true);
        }
    }
}
