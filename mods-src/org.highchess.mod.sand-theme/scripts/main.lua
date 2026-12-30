
-- «Песочная тема»: переопределяет палитру приложения и доски.
local colors = {
    background = "#1B1712",
    surface = "#2A231C",
    surfaceHigh = "#3A3027",
    primary = "#E0A45E",
    onPrimary = "#20150B",
    text = "#F4EEE3",
    muted = "#B8A894",
    brown = "#A9784A",
    brownDark = "#6F4E32",
    boardLight = "#F0E1C4",
    boardDark = "#B8875A",
    highlight = "#99F6D36B",
    selected = "#88F6D36B",
    legalDot = "#661F1A14",
    check = "#AAE04A4A",
    lightPiece = "#FFFDF7",
    darkPiece = "#221A13"
}

for key, value in pairs(colors) do
    hc.theme.set(key, value)
end

hc.ui.addMenuItem("Песочная тема", function()
    hc.app.toast("Песочная тема активна. Отключите мод, чтобы вернуть исходные цвета.")
end)
