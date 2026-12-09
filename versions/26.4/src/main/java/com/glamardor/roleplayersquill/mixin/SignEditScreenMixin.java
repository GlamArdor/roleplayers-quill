package com.glamardor.roleplayersquill.mixin;

import com.glamardor.roleplayersquill.config.QuillConfig;
import com.glamardor.roleplayersquill.screen.CodeToolbar;
import com.glamardor.roleplayersquill.screen.IconButton;
import com.glamardor.roleplayersquill.screen.SymbolBar;
import com.glamardor.roleplayersquill.screen.SymbolPanel;
import com.glamardor.roleplayersquill.text.LegacyCodec;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * A row of symbols on the sign editor.
 *
 * <p>Symbols rather than formatting, because a sign's colour and its glow come from dye and a glow
 * ink sac, not from anything a client can write into the text. What a sign does want is the same
 * thing a chat message wants: the quotation marks, the arrows, the little decorations, without
 * hunting for them somewhere else first.
 *
 * <p>Formatting codes are still available behind the same setting the chat uses, off by default.
 *
 * <p>Since 26.4 the editor is four ordinary text boxes laid out with the sign in the middle of the
 * screen and Done at the very bottom, so everything here is placed against those rather than
 * against fixed offsets from the top.
 */
@Mixin(AbstractSignEditScreen.class)
public abstract class SignEditScreenMixin extends Screen {
	@Shadow
	@Final
	private String[] messages;

	@Shadow
	@Final
	protected net.minecraft.world.level.block.entity.SignBlockEntity sign;

	/** Whether the whole browser is showing under the sign. Survives the rebuild it causes. */
	@Unique
	private boolean roleplayersquill$symbolsOpen;

	/**
	 * The row that was being typed into last. A click on one of this mod's buttons takes the focus
	 * off the row, and the symbol still has to land where the cursor was.
	 */
	@Unique
	private EditBox roleplayersquill$lastRow;

	protected SignEditScreenMixin(Component title) {
		super(title);
	}

	/** Every widget this mod put on the screen, so that they can be taken off again on their own. */
	@Unique
	private final List<GuiEventListener> roleplayersquill$ours = new ArrayList<>();

	@Inject(method = "init", at = @At("TAIL"))
	private void roleplayersquill$addToolbar(CallbackInfo ci) {
		roleplayersquill$ours.clear();
		roleplayersquill$lastRow = null;
		roleplayersquill$build();
	}

	/**
	 * Builds this mod's widgets again and nothing else.
	 *
	 * <p>Paging the row of symbols, or opening the strip under the sign, used to rebuild the whole
	 * screen. That runs the sign editor's own init again, and other mods hook it: Litematica, with
	 * its sign text paste on, writes the text of the sign in a loaded schematic over all four rows
	 * every time it runs – and an empty sign in the schematic wipes the real one.
	 */
	@Unique
	private void roleplayersquill$rebuild() {
		for (GuiEventListener element : roleplayersquill$ours) {
			removeWidget(element);
		}
		roleplayersquill$ours.clear();
		EditBox row = roleplayersquill$row();
		setFocused(row);
		roleplayersquill$build();
	}

	@Unique
	private <T extends GuiEventListener & net.minecraft.client.gui.components.Renderable
			& net.minecraft.client.gui.narration.NarratableEntry> void roleplayersquill$add(T widget) {
		addRenderableWidget(widget);
		roleplayersquill$ours.add(widget);
	}

	/** The sign's own four rows, top to bottom: the text boxes on the screen that are not ours. */
	@Unique
	private List<EditBox> roleplayersquill$rows() {
		List<EditBox> rows = new ArrayList<>();
		for (GuiEventListener child : children()) {
			if (child instanceof EditBox box && !roleplayersquill$ours.contains(box)) {
				rows.add(box);
			}
		}
		return rows;
	}

	/** The row to write into: the one in focus, else the last one that was, else the first. */
	@Unique
	private EditBox roleplayersquill$row() {
		List<EditBox> rows = roleplayersquill$rows();
		if (getFocused() instanceof EditBox focused && rows.contains(focused)) {
			roleplayersquill$lastRow = focused;
		}
		if (roleplayersquill$lastRow != null && rows.contains(roleplayersquill$lastRow)) {
			return roleplayersquill$lastRow;
		}
		return rows.isEmpty() ? null : rows.get(0);
	}

	/**
	 * Puts text in at the cursor of a row, over the selection if there is one.
	 *
	 * <p>Not through the box's own insertText: the sign's boxes strip formatting codes from anything
	 * inserted, and the codes toolbar is there precisely to put them in. The sign's width limit is
	 * kept the way the box keeps it: a longer line is refused unless it was already too long.
	 */
	@Unique
	private void roleplayersquill$insert(String text) {
		EditBox row = roleplayersquill$row();
		if (row == null) {
			return;
		}
		String value = row.getValue();
		int cursor = row.getCursorPosition();
		int highlight = ((TextFieldWidgetAccessor) row).roleplayersquill$highlightPos();
		int start = Math.min(cursor, highlight);
		int end = Math.max(cursor, highlight);
		String mended = value.substring(0, start) + text + value.substring(end);
		int width = this.font.width(mended);
		if (width > sign.getMaxTextLineWidth() && width > this.font.width(value)) {
			return;
		}
		row.setValue(mended);
		row.moveCursorTo(start + text.length(), false);
		setFocused(row);
	}

	@Unique
	private void roleplayersquill$build() {
		QuillConfig config = QuillConfig.get();
		if (!config.signEditor) {
			return;
		}
		AbstractSignEditScreen owner = (AbstractSignEditScreen) (Object) this;
		java.util.function.Consumer<String> insert = this::roleplayersquill$insert;

		// Just above the Done button, which since 26.4 sits in the footer at the bottom.
		int y = roleplayersquill$doneTop() - IconButton.SIZE - 4;
		int toolbarTop = config.chatFormatting ? y - IconButton.SIZE - 1 : y;
		// Between the sign and the toolbars, where there is usually room for the whole browser. When
		// there is not – a small window, or a large GUI scale – the button falls back to a window of its own.
		int stripTop = this.height / 2 + 56;
		int room = toolbarTop - 4 - stripTop;
		boolean canDock = room >= SymbolPanel.minimumHeight();

		List<IconButton> symbols = SymbolBar.build(owner, Math.min(this.width - 20, 320), insert,
				this::roleplayersquill$rebuild, canDock ? () -> {
					roleplayersquill$symbolsOpen = !roleplayersquill$symbolsOpen;
					roleplayersquill$rebuild();
				} : null);
		SymbolBar.place(symbols, this.width / 2 - symbols.size() * (IconButton.SIZE + 1) / 2, y);
		for (IconButton button : symbols) {
			roleplayersquill$add(button);
		}

		if (canDock && roleplayersquill$symbolsOpen) {
			int stripWidth = Math.min(SymbolPanel.WIDTH, this.width - 20);
			SymbolPanel panel = new SymbolPanel(insert);
			// The strip looks after its own drawing and its own clicks here. A sign editor declares
			// no mouseClicked of its own, so there is nothing to inject into to hand it the click.
			panel.drawItself();
			panel.layout(this.width / 2 - stripWidth / 2, stripTop, stripWidth, Math.min(room, 128),
					this::roleplayersquill$add, this.font);
		}

		roleplayersquill$addClipboard();

		if (config.chatFormatting) {
			List<IconButton> codes = CodeToolbar.build(owner, LegacyCodec.SECTION, insert);
			CodeToolbar.place(codes, this.width / 2, toolbarTop);
			for (IconButton button : codes) {
				roleplayersquill$add(button);
			}
		}
	}

	/**
	 * Hands the keyboard back to the sign after one of this mod's buttons was clicked.
	 *
	 * <p>A click leaves the focus on the button, and the next letter typed would go nowhere – or a
	 * space would press the button again. The search box of the strip is a text box of its own and
	 * keeps the focus.
	 */
	@Inject(method = "keyPressed", at = @At("HEAD"))
	private void roleplayersquill$backToSign(net.minecraft.client.input.KeyEvent event,
			org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		GuiEventListener focused = getFocused();
		if (focused != null && !(focused instanceof EditBox) && roleplayersquill$ours.contains(focused)) {
			setFocused(roleplayersquill$row());
		}
	}

	/** The top of the Done button, or where the footer puts it when it cannot be found. */
	@Unique
	private int roleplayersquill$doneTop() {
		for (GuiEventListener child : children()) {
			if (child instanceof Button button && button.getMessage().equals(CommonComponents.GUI_DONE)) {
				return button.getY();
			}
		}
		return this.height - 27;
	}

	/**
	 * Keeps the sign open on the server while one of this mod's windows is over it.
	 *
	 * <p>The game sends a sign's text the moment its editor is replaced, and the server takes that as
	 * the end of the edit: it saves the text and stops letting this player change the sign. So a
	 * symbol picked in the browser, and everything typed after coming back, was refused when the sign
	 * was finished. The text now goes when the editor really closes, with everything in it.
	 */
	@Inject(method = "removed", at = @At("HEAD"), cancellable = true)
	private void roleplayersquill$keepEditing(CallbackInfo ci) {
		if (com.glamardor.roleplayersquill.screen.Detour.isLeaving(this)) {
			ci.cancel();
		}
	}

	/**
	 * Copy, paste and clear, in a column to the left of the sign, as Stendhal has them.
	 *
	 * <p>Through the system clipboard, one row to a line, so a sign can be copied onto another sign
	 * or written somewhere else first and pasted in whole. Pasting replaces all four rows: a row the
	 * clipboard has no line for is emptied, and a line too wide for the sign is cut where the sign
	 * would have stopped taking letters.
	 */
	@Unique
	private void roleplayersquill$addClipboard() {
		java.util.function.BooleanSupplier written = () -> {
			for (String line : messages) {
				if (line != null && !line.isEmpty()) {
					return true;
				}
			}
			return false;
		};
		List<IconButton> buttons = List.of(
				new IconButton(0, 0, com.glamardor.roleplayersquill.screen.Icons.PAGE_COPY,
						Component.translatable("roleplayersquill.tool.sign_copy"), this::roleplayersquill$copy)
						.onlyWhen(written),
				new IconButton(0, 0, com.glamardor.roleplayersquill.screen.Icons.PAGE_PASTE,
						Component.translatable("roleplayersquill.tool.sign_paste"), this::roleplayersquill$paste),
				new IconButton(0, 0, com.glamardor.roleplayersquill.screen.Icons.CLEAR,
						Component.translatable("roleplayersquill.tool.sign_clear"),
						() -> roleplayersquill$setAll(new String[0])).onlyWhen(written));
		int x = this.width / 2 - 64 - IconButton.SIZE;
		int top = roleplayersquill$textMiddle() - (buttons.size() * (IconButton.SIZE + 1)) / 2;
		for (int i = 0; i < buttons.size(); i++) {
			IconButton button = buttons.get(i);
			button.setPosition(x, top + i * (IconButton.SIZE + 1));
			roleplayersquill$add(button);
		}
	}

	/** Halfway down the sign's four rows, so the column stands level with the writing. */
	@Unique
	private int roleplayersquill$textMiddle() {
		List<EditBox> rows = roleplayersquill$rows();
		if (rows.isEmpty()) {
			return this.height / 2;
		}
		EditBox last = rows.get(rows.size() - 1);
		return (rows.get(0).getY() + last.getY() + last.getHeight()) / 2;
	}

	@Unique
	private void roleplayersquill$copy() {
		int last = messages.length;
		while (last > 0 && (messages[last - 1] == null || messages[last - 1].isEmpty())) {
			last--;
		}
		StringBuilder out = new StringBuilder();
		for (int row = 0; row < last; row++) {
			if (row > 0) {
				out.append('\n');
			}
			out.append(messages[row] == null ? "" : messages[row]);
		}
		this.minecraft.keyboardHandler.setClipboard(out.toString());
	}

	@Unique
	private void roleplayersquill$paste() {
		String clipboard = this.minecraft.keyboardHandler.getClipboard();
		if (clipboard == null || clipboard.isEmpty()) {
			return;
		}
		roleplayersquill$setAll(clipboard.split("\r?\n|\r", -1));
	}

	/** Writes every row through its own box, so the screen's responder moves the sign in the world too. */
	@Unique
	private void roleplayersquill$setAll(String[] lines) {
		int width = sign.getMaxTextLineWidth();
		List<EditBox> rows = roleplayersquill$rows();
		for (int row = 0; row < rows.size(); row++) {
			String line = row < lines.length ? net.minecraft.util.StringUtil.filterText(lines[row]) : "";
			rows.get(row).setValue(this.font.plainSubstrByWidth(line, width));
		}
		EditBox row = roleplayersquill$row();
		if (row != null) {
			row.moveCursorToEnd(false);
			setFocused(row);
		}
	}

	/**
	 * The spelling of what is on the sign, marked under the sign's own lettering.
	 *
	 * <p>Drawn with the sign's background, under its rows: the marks sit below the letters, so
	 * nothing drawn later covers them, and the rows are plain centred text boxes whose layout is
	 * repeated here.
	 *
	 * <p>Marks and no menu. A sign holds four short lines and is usually a name on a shop, so the
	 * useful half of this is seeing that something is wrong; the whole line can be retyped in the
	 * time it takes to open anything.
	 */
	@Inject(method = "extractBackground", at = @At("TAIL"))
	private void roleplayersquill$spelling(GuiGraphicsExtractor context, CallbackInfo ci) {
		if (!com.glamardor.roleplayersquill.screen.SpellMarks.wanted()) {
			return;
		}
		for (EditBox row : roleplayersquill$rows()) {
			String line = row.getValue();
			if (line.isBlank()) {
				continue;
			}
			int first = Math.min(((TextFieldWidgetAccessor) row).roleplayersquill$firstCharacterIndex(), line.length());
			String shown = this.font.plainSubstrByWidth(line.substring(first), row.getWidth());
			int left = row.getX() + (row.getWidth() - this.font.width(shown)) / 2;
			com.glamardor.roleplayersquill.screen.SpellMarks.draw(context, line,
					index -> left + this.font.width(line.substring(first, Math.max(first, Math.min(index, line.length())))),
					row.getY(), row.getX(), row.getX() + row.getWidth());
		}
	}
}
