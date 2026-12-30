
-- «Русская нотация»: переводит SAN в русские обозначения фигур.
local pieces = { K = "Кр", Q = "Ф", R = "Л", B = "С", N = "К" }

hc.ui.notation(function(ctx)
    local san = tostring(ctx.san or "")
    if san == "" then return san end
    local out = san
    local first = out:sub(1, 1)
    if pieces[first] then out = pieces[first] .. out:sub(2) end
    out = out:gsub("x", "×")
    out = out:gsub("=(%u)", function(p) return "=" .. (pieces[p] or p) end)
    return out
end)
