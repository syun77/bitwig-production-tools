// Regenerate after changing Prism XT controls or presets. See README.
#include "../../vst/prism xt/prism/Presets.h"
#include <iostream>
#include <iomanip>
#include <map>
#include <vector>
int main() {
    std::map<std::string, std::vector<float>> rows;
    for (int id = 0; id < 5; ++id) {
        auto c = prism::factory(id);
        c.visit([&](const char *page, const char *name, float value, float lo, float hi, float step) {
            auto &row = rows[std::string("PX ") + page + " " + name];
            if (!id) row = {lo, hi, step};
            row.push_back((value-lo)/(hi-lo));
        });
    }
    for (const auto &[name, values] : rows) {
        if (values.size()!=8) return 1;
        std::cout << name << std::setprecision(9);
        for (float value : values) std::cout << '\t' << value;
        std::cout << '\n';
    }
}
