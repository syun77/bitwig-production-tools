Patch p;
Note n;
constexpr float inv = 1.f / 48000;
for (int i = 0; i < layers; i++) {
    p.layer[i].level = .7f;
    p.layer[i].solo = 1;
    p.updateSolo();
    n.start(60, 1, 1, p, inv, 1);
    float energy = 0;
    for (int j = 0; j < 2048; j++)
        energy += std::abs(n.tick(p, inv).l);
    assert(energy > 1);
    p.layer[i].mute = 1;
    assert(n.tick(p, inv).l == 0);
    p.layer[i].mute = p.layer[i].solo = 0;
}
n.gate = false;
for (int i = 0; i < 15000; i++)
    n.tick(p, inv);
assert(n.key == -1);
std::cout << "Layers OK\n";
